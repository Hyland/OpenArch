/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.ecm.core.mongodb.kv;

import static com.hyland.openarch.runtime.mongodb.MongoDBConnectionService.MONGODB_TRANSIENT_TRANSACTION_ERROR_LABEL;
import static com.hyland.openarch.runtime.mongodb.MongoDBConnectionService.MONGODB_WRITE_CONFLICT;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Updates.inc;
import static com.mongodb.client.model.Updates.set;
import static com.mongodb.client.model.Updates.unset;
import static java.nio.charset.StandardCharsets.UTF_8;
import static jakarta.servlet.http.HttpServletResponse.SC_SERVICE_UNAVAILABLE;

import java.nio.charset.CharacterCodingException;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.hyland.openarch.ecm.core.api.ConcurrentUpdateException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.AbstractKeyValueStoreProvider;
import com.hyland.openarch.runtime.kv.KeyValueStoreDescriptor;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoCommandException;
import com.mongodb.MongoException;
import com.mongodb.client.ClientSession;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;

/**
 * MongoDB implementation of a Key/Value Store Provider.
 * <p>
 * The following configuration properties are available:
 * <ul>
 * <li>collection: the MongoDB collection prefix to use, the default is "kv". This will be followed by the Store name.
 * </ul>
 * <p>
 * This implementation supports transactions: a store contributed with {@code transactional="true"} does all its work
 * in the MongoDB session of the current transaction, see {@link MongoDBConnectionService#getOrCreateSession}.
 *
 * @since 9.3
 */
public class MongoDBKeyValueStore extends AbstractKeyValueStoreProvider {

    private static final Logger log = LogManager.getLogger(MongoDBKeyValueStore.class);

    public static final String COLLECTION_PROP = "collection";

    public static final String COLLECTION_DEFAULT = "kv";

    public static final String ID_KEY = "_id";

    public static final String VALUE_KEY = "v";

    public static final String TTL_KEY = "ttl";

    public static final Double ONE = Double.valueOf(1);

    protected MongoCollection<Document> coll;

    private final MongoDBConnectionService mongoService;

    /**
     * Legacy XML construction path. Spring-native factories should use the dependency-injecting constructor.
     */
    public MongoDBKeyValueStore() {
        mongoService = null;
    }

    public MongoDBKeyValueStore(MongoDBConnectionService mongoService) {
        this.mongoService = Objects.requireNonNull(mongoService, "MongoDB connection service must not be null");
    }

    private MongoDBConnectionService getMongoService() {
        if (mongoService != null) {
            return mongoService;
        }
        return Objects.requireNonNull(Framework.getService(MongoDBConnectionService.class),
                "MongoDB connection service is not registered");
    }

    @Override
    protected boolean supportsTransactions() {
        return true;
    }

    @Override
    public void initialize(KeyValueStoreDescriptor descriptor) {
        super.initialize(descriptor);
        Map<String, String> properties = descriptor.properties;
        // find which collection prefix to use
        String collectionName = properties.get(COLLECTION_PROP);
        if (StringUtils.isBlank(collectionName)) {
            collectionName = COLLECTION_DEFAULT;
        }
        collectionName += "." + name;
        // get a connection to MongoDB
        MongoDatabase database = getMongoService().getDatabase();
        coll = database.getCollection(collectionName);
        // make sure TTL works by creating the appropriate index
        IndexOptions indexOptions = new IndexOptions().expireAfter(Long.valueOf(0), TimeUnit.SECONDS);
        coll.createIndex(new Document(TTL_KEY, ONE), indexOptions);
    }

    /**
     * Checks that this store is not transactional, for operations whose result could not be acted upon before the
     * transaction commits.
     */
    protected void checkNotTransactional(String operation) {
        if (transactional) {
            throw new UnsupportedOperationException(
                    operation + " cannot be used on a transactional key/value store: " + name);
        }
    }

    /**
     * Gets the MongoDB session in which the operations of this store must take place, or {@code null} if this store is
     * not transactional.
     * <p>
     * If this store is the first MongoDB-based store or repository connection to need a session in the current
     * transaction, one is lazily created, see {@link MongoDBConnectionService#getOrCreateSession}.
     *
     * @return the session, or {@code null}
     * @throws IllegalStateException if this store is transactional but no transaction is active
     */
    protected ClientSession getSession() {
        if (!transactional) {
            return null;
        }
        try {
            return getMongoService().getOrCreateSession();
        } catch (IllegalStateException e) {
            throw new IllegalStateException(
                    "No active MongoDB transaction to take part in for key/value store: " + name, e);
        }
    }

    @Override
    public Stream<String> keyStream() {
        return keyStream(Filters.empty());
    }

    @Override
    public Stream<String> keyStream(String prefix) {
        Document filter = new Document(ID_KEY, Pattern.compile('^' + Pattern.quote(prefix)));
        return getProjection(filter);
    }

    @Override
    public Stream<String> keyStreamWithoutTTL() {
        Bson filter = Filters.not(Filters.exists(TTL_KEY));
        return getProjection(filter);
    }

    @Override
    public Stream<String> keyStreamWithoutTTL(String prefix) {
        Bson filter = Filters.not(Filters.exists(TTL_KEY));
        filter = Filters.and(filter, Filters.regex(ID_KEY, Pattern.compile('^' + Pattern.quote(prefix))));
        return getProjection(filter);
    }

    private Stream<String> getProjection(Bson filter) {
        return keyStream(filter);
    }

    private Stream<String> keyStream(Bson filter) {
        FindIterable<Document> it = find(filter);
        return StreamSupport.stream(it.projection(include(ID_KEY)).spliterator(), false)
                            .map(doc -> doc.getString(ID_KEY));
    }

    /** Sanitizes an object so that it can be logged without risking log injection attacks. */
    private static String sanitized(Object o) {
        return String.valueOf(o).replaceAll("[\n\r\t]", "_");
    }

    @Override
    public void close() {
        coll = null;
    }

    @Override
    public void clear() {
        log.trace("MongoDB: CLEAR");
        deleteMany(Filters.empty());
    }

    public boolean remove(String key) {
        Bson filter = Filters.eq(ID_KEY, key);
        log.trace("MongoDB: DEL {}", () -> sanitized(key));
        DeleteResult res = deleteOne(filter);
        return res.getDeletedCount() == 1;
    }

    // if possible, store the bytes as a UTF-8 string
    protected static Object toStorage(byte[] bytes) {
        try {
            return bytesToString(bytes);
        } catch (CharacterCodingException e) {
            // could not decode as UTF-8, use a binary
            return new Binary(bytes);
        }
    }

    protected byte[] toBytes(Object value) {
        if (value instanceof String stringVal) {
            return stringVal.getBytes(UTF_8);
        } else if (value instanceof Long longVal) {
            return longVal.toString().getBytes(UTF_8);
        } else if (value instanceof Binary binaryVal) {
            return binaryVal.getData();
        }
        return null;
    }

    protected String toString(Object value) {
        if (value instanceof String stringVal) {
            return stringVal;
        } else if (value instanceof Long longVal) {
            return longVal.toString();
        } else if (value instanceof Binary binaryVal) {
            byte[] bytes = binaryVal.getData();
            try {
                return bytesToString(bytes);
            } catch (CharacterCodingException e) {
                return null;
            }
        }
        return null;
    }

    protected Long toLong(Object value) throws NumberFormatException { // NOSONAR
        if (value instanceof Long longVal) {
            return longVal;
        } else if (value instanceof String stringVal) {
            return Long.valueOf(stringVal);
        } else if (value instanceof Binary binaryVal) {
            byte[] bytes = binaryVal.getData();
            return bytesToLong(bytes);
        }
        return null;
    }

    @Override
    public byte[] get(String key) {
        Object value = getObject(key);
        if (value == null) {
            return null;
        }
        byte[] bytes = toBytes(value);
        if (bytes != null) {
            return bytes;
        }
        throw new UnsupportedOperationException(value.getClass().getName());
    }

    @Override
    public String getString(String key) {
        Object value = getObject(key);
        if (value == null) {
            return null;
        }
        String stringValue = toString(value);
        if (stringValue != null) {
            return stringValue;
        }
        throw new IllegalArgumentException("Value is not a String for key: " + key);
    }

    @Override
    public Long getLong(String key) throws NumberFormatException { // NOSONAR
        Object value = getObject(key);
        if (value == null) {
            return null;
        }
        Long longValue = toLong(value);
        if (longValue != null) {
            return longValue;
        }
        throw new NumberFormatException("Value is not a Long for key: " + key);
    }

    protected Object getObject(String key) {
        Bson filter = Filters.eq(ID_KEY, key);
        Document doc = find(filter).first();
        if (doc == null) {
            log.trace("MongoDB: GET {} = null", () -> sanitized(key));
            return null;
        }
        Object value = doc.get(VALUE_KEY);
        log.trace("MongoDB: GET {} = {}", () -> sanitized(key), () -> sanitized(value));
        return value;
    }

    @Override
    public Map<String, byte[]> get(Collection<String> keys) {
        Map<String, byte[]> map = new HashMap<>(keys.size());
        Consumer<Document> block = doc -> {
            String key = doc.getString(ID_KEY);
            Object value = doc.get(VALUE_KEY);
            if (value != null) {
                byte[] bytes = toBytes(value);
                if (bytes == null) {
                    throw new UnsupportedOperationException(String.format(
                            "Value of class %s is not supported for key: %s", value.getClass().getName(), key));
                }
                map.put(key, bytes);
            }
        };
        findByKeys(keys, block);
        return map;
    }

    @Override
    public Map<String, String> getStrings(Collection<String> keys) {
        Map<String, String> map = new HashMap<>(keys.size());
        Consumer<Document> block = doc -> {
            String key = doc.getString(ID_KEY);
            Object value = doc.get(VALUE_KEY);
            if (value != null) {
                String strValue = toString(value);
                if (strValue == null) {
                    throw new IllegalArgumentException("Value is not a String for key: " + key);
                }
                map.put(key, strValue);
            }
        };
        findByKeys(keys, block);
        return map;
    }

    @Override
    public Map<String, Long> getLongs(Collection<String> keys) throws NumberFormatException { // NOSONAR
        Map<String, Long> map = new HashMap<>(keys.size());
        Consumer<Document> block = doc -> {
            String key = doc.getString(ID_KEY);
            Object value = doc.get(VALUE_KEY);
            if (value != null) {
                Long longValue = toLong(value);
                if (longValue == null) {
                    throw new IllegalArgumentException("Value is not a Long for key: " + key);
                }
                map.put(key, longValue);
            }
        };
        findByKeys(keys, block);
        return map;
    }

    /**
     * @since 9.10
     */
    protected void findByKeys(Collection<String> keys, Consumer<Document> block) {
        Bson filter = Filters.in(ID_KEY, keys);
        find(filter).projection(include(ID_KEY, VALUE_KEY)).forEach(block);
    }

    protected Date getDateFromTTL(long ttl) {
        return new Date(System.currentTimeMillis() + ttl * 1000);
    }

    @Override
    public void put(String key, byte[] bytes, long ttl) {
        put(key, toStorage(bytes), ttl);
    }

    @Override
    public void put(String key, String string) {
        put(key, (Object) string, 0);
    }

    @Override
    public void put(String key, String string, long ttl) {
        put(key, (Object) string, ttl);
    }

    @Override
    public void put(String key, Long value) {
        put(key, (Object) value, 0);
    }

    @Override
    public void put(String key, Long value, long ttl) {
        put(key, (Object) value, ttl);
    }

    protected void put(String key, Object value, long ttl) {
        Bson filter = Filters.eq(ID_KEY, key);
        if (value == null) {
            log.trace("MongoDB: DEL {}", () -> sanitized(key));
            deleteOne(filter);
        } else {
            Document doc = new Document(VALUE_KEY, value);
            addTTL(doc, ttl);
            log.trace("MongoDB: PUT {} = {}{}", () -> sanitized(key), () -> sanitized(value),
                    () -> ttl == 0 ? "" : " (TTL " + ttl + ")");
            replaceOne(filter, doc, new ReplaceOptions().upsert(true));
        }
    }

    protected void addTTL(Document doc, long ttl) {
        if (ttl != 0) {
            doc.append(TTL_KEY, getDateFromTTL(ttl));
        }
    }

    @Override
    public boolean setTTL(String key, long ttl) {
        Bson filter = Filters.eq(ID_KEY, key);
        Bson update;
        if (ttl == 0) {
            update = unset(TTL_KEY);
        } else {
            update = set(TTL_KEY, getDateFromTTL(ttl));
        }
        log.trace("MongoDB: SETTTL {} = {}", () -> sanitized(key), () -> ttl);
        UpdateResult res = updateOne(filter, update);
        return res.getModifiedCount() == 1;
    }

    @Override
    public boolean compareAndSet(String key, byte[] expected, byte[] value, long ttl) {
        return compareAndSet(key, toStorage(expected), toStorage(value), ttl);
    }

    @Override
    public boolean compareAndSet(String key, String expected, String value, long ttl) {
        return compareAndSet(key, (Object) expected, (Object) value, ttl);
    }

    protected boolean compareAndSet(String key, Object expected, Object value, long ttl) {
        checkNotTransactional("compareAndSet");
        Bson filter = Filters.eq(ID_KEY, key);
        if (expected == null && value == null) {
            // check that document doesn't exist
            Document doc = coll.find(filter).first();
            boolean set = doc == null;
            log.trace("MongoDB: TEST {} = null ? {}", () -> sanitized(key), () -> set ? "NOP" : "FAILED");
            return set;
        } else if (expected == null) {
            // set value if no document already exists: regular insert
            Document doc = new Document(ID_KEY, key).append(VALUE_KEY, value);
            addTTL(doc, ttl);
            boolean set;
            try {
                coll.insertOne(doc);
                set = true;
            } catch (MongoException e) {
                if (ErrorCategory.fromErrorCode(e.getCode()) != ErrorCategory.DUPLICATE_KEY) {
                    throw translateMongoException(e);
                }
                set = false;
            }
            boolean fset = set; // effectively final variable needed for lambda below
            log.trace("MongoDB: TEST {} = null ? {}", () -> sanitized(key),
                    () -> fset ? "SET " + sanitized(value) : "FAILED");
            return set;
        } else if (value == null) {
            // delete if previous value exists
            filter = Filters.and(filter, Filters.eq(VALUE_KEY, expected));
            DeleteResult res;
            try {
                res = coll.deleteOne(filter);
            } catch (MongoException e) {
                throw translateMongoException(e);
            }
            boolean set = res.getDeletedCount() == 1;
            log.trace("MongoDB: TEST {} = {} ? {}", () -> sanitized(key), () -> sanitized(expected),
                    () -> set ? "DEL" : "FAILED");
            return set;
        } else {
            // replace if previous value exists
            filter = Filters.and(filter, Filters.eq(VALUE_KEY, expected));
            Document doc = new Document(VALUE_KEY, value);
            addTTL(doc, ttl);
            UpdateResult res;
            try {
                res = coll.replaceOne(filter, doc);
            } catch (MongoException e) {
                throw translateMongoException(e);
            }
            boolean set = res.getModifiedCount() == 1;
            log.trace("MongoDB: TEST {} = {} ? {}", () -> sanitized(key), () -> sanitized(expected),
                    () -> set ? "SET " + sanitized(value) : "FAILED");
            return set;
        }
    }

    @Override
    public long addAndGet(String key, long delta) throws NumberFormatException { // NOSONAR
        checkNotTransactional("addAndGet");
        Bson filter = Filters.eq(ID_KEY, key);
        Bson update = inc(VALUE_KEY, Long.valueOf(delta));
        Document result;
        try {
            result = coll.findOneAndUpdate(filter, update,
                    new FindOneAndUpdateOptions().upsert(true).returnDocument(ReturnDocument.AFTER));
        } catch (MongoCommandException e) {
            RuntimeException translated = translateMongoException(e);
            if (translated != e) {
                throw translated;
            }
            // Cannot apply $inc to a value of non-numeric type; code: 16837
            // - MongoDB: "Cannot apply $inc"
            // - DocumentDB: "Cannot update value"
            if (!e.getMessage().contains("Cannot apply $inc") && !e.getMessage().contains("Cannot update value")) {
                throw new RepositoryException(e);
            }
            // for compatibility with other backends that don't have datatypes,
            // try to interpret the value as the string representation of an integer
            // (this keeps the underlying format as a String though)
            return addAndGetGeneric(key, delta);
        } catch (MongoException e) {
            throw translateMongoException(e);
        }
        if (result == null) {
            throw new RepositoryException("Unexpected null result, upsert failed for key: " + key);
        }
        return ((Long) result.get(VALUE_KEY)).longValue();
    }

    // works on any representation that can be converted to a Long
    protected long addAndGetGeneric(String key, long delta) throws NumberFormatException { // NOSONAR
        for (;;) {
            Object value = getObject(key);
            long result;
            if (value == null) {
                result = delta;
            } else {
                Long base = toLong(value);
                if (base == null) {
                    throw new NumberFormatException("Value is not a Long for key: " + key);
                }
                result = base.longValue() + delta;
            }
            Object newValue = Long.valueOf(result);
            if (compareAndSet(key, value, newValue, 0)) {
                return result;
            }
            // else loop to try again
        }
    }

    protected FindIterable<Document> find(Bson filter) {
        ClientSession session = getSession();
        if (session != null) {
            return coll.find(session, filter);
        } else {
            return coll.find(filter);
        }
    }

    protected RuntimeException translateMongoException(MongoException e) {
        if (e.getCode() == MONGODB_WRITE_CONFLICT) {
            return new ConcurrentUpdateException("MongoDB write conflict", e);
        }
        if (e.hasErrorLabel(MONGODB_TRANSIENT_TRANSACTION_ERROR_LABEL)) {
            return new RepositoryException("MongoDB transaction failed with a transient error", e,
                    SC_SERVICE_UNAVAILABLE);
        }
        return e;
    }

    protected DeleteResult deleteOne(Bson filter) {
        ClientSession session = getSession();
        try {
            if (session != null) {
                return coll.deleteOne(session, filter);
            } else {
                return coll.deleteOne(filter);
            }
        } catch (MongoException e) {
            throw translateMongoException(e);
        }
    }

    protected DeleteResult deleteMany(Bson filter) {
        ClientSession session = getSession();
        try {
            if (session != null) {
                return coll.deleteMany(session, filter);
            } else {
                return coll.deleteMany(filter);
            }
        } catch (MongoException e) {
            throw translateMongoException(e);
        }
    }

    protected UpdateResult updateOne(Bson filter, Bson update) {
        ClientSession session = getSession();
        try {
            if (session != null) {
                return coll.updateOne(session, filter, update);
            } else {
                return coll.updateOne(filter, update);
            }
        } catch (MongoException e) {
            throw translateMongoException(e);
        }
    }

    protected void replaceOne(Bson filter, Document replacement, ReplaceOptions options) {
        ClientSession session = getSession();
        try {
            if (session != null) {
                coll.replaceOne(session, filter, replacement, options);
            } else {
                coll.replaceOne(filter, replacement, options);
            }
        } catch (MongoException e) {
            throw translateMongoException(e);
        }
    }

}
