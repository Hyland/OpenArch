# OpenArch Runtime Idempotency

Idempotency support for OpenArch operations using a key-value store backend.

## Purpose

Ensures that state-mutating operations are executed at most once, even when called multiple times with the same idempotency key. This is essential when operations are protected by retry patterns — idempotency guarantees that retries do not cause duplicate side effects.

## Features

- **Idempotent operation execution** - Cache results based on idempotency keys
- **Failure recording** - Cache and replay exceptions to maintain consistency
- **Configurable TTL** - Control how long results are cached (default: 24 hours)
- **KeyValueService backend** - Uses the existing OpenArch key-value store infrastructure

## Architecture

### Key Components

1. **IdempotencyEntry** - Wraps a cached outcome: pending (claimed), success or failure
2. **IdempotencyHandler** - Interface for idempotent operation execution
3. **KeyValueStoreIdempotencyHandler** - KV store-based implementation, also usable directly with
   a custom store name, namespace and TTL

### Dependency Flow

```
hxpr-commands → openarch-runtime-cluster-api → openarch-runtime-kv
hxpr-async-tasks-aws → openarch-runtime-cluster-api → openarch-runtime-kv
```

## Usage

### Basic Example

Inject the context-owned `IdempotencyHandler` bean through a constructor. Register the result type before
executing operations so cached values can be deserialized on replay.

```java
import java.util.function.Supplier;

import org.springframework.stereotype.Service;

import com.hyland.openarch.runtime.idempotency.IdempotencyHandler;
import com.hyland.openarch.runtime.idempotency.IdempotencyResultTypeRegistry;

@Service
public class ExampleService {

    private final IdempotencyHandler handler;

    public ExampleService(IdempotencyHandler handler) {
        this.handler = handler;
        IdempotencyResultTypeRegistry.register("string", String.class);
    }

    public IdempotencyHandler.Outcome<String> performOnce(String clientKey, Supplier<String> operation) {
        return handler.execute(clientKey, "string", operation);
    }
}
```

The client key uniquely identifies the operation. Check `outcome.isFailure()` before consuming `outcome.value()`;
`outcome.replay()` indicates whether the outcome came from the cache.

### Integration with Retry Patterns

When combined with retry mechanisms (from HXCS-8624):

```
Retry → Idempotency → Circuit Breaker
```

1. Retry detects transient failures and retries the operation
2. Idempotency ensures the same result is returned or exception is replayed
3. Circuit breaker protects against cascading failures

## Configuration

`IdempotencyAutoConfiguration` is listed in this module's `AutoConfiguration.imports`, so Spring Boot discovers
it without consumer-specific imports. It supplies a context-owned handler using an injected `KeyValueService` and the
defaults declared on `IdempotencyHandler`: `DEFAULT_STORE_NAME` (`idempotency`),
`DEFAULT_IDEMPOTENCY_NAMESPACE` (`idempotency:`), and `DEFAULT_TTL` (24 hours).
It backs off when an application supplies its own `IdempotencyHandler` bean. A custom handler can use
`KeyValueStoreIdempotencyHandler` with an explicit `KeyValueService`, store name, namespace, and `Duration` TTL.

There is no global feature toggle. The REST tenant id used when building idempotency keys can be configured in
`application.properties`:

```properties
openarch.idempotency.tenant-id=default
```

## Testing

Run unit tests:

```bash
mvn test -pl community/modules/runtime/openarch-runtime-cluster-api -Dtest='*Idempotency*Test'
```

Tests verify:
- Result success/failure handling
- Cache hit/miss scenarios
- Exception replay behavior

## Implementation Notes

- **Spring ownership** - Auto-configuration supplies the handler bean; consumers use constructor injection
- **Thread-safe** via KeyValueService's underlying implementation
- **Failure is cached** - Exceptions are also recorded and replayed on duplicate requests
- **JSON results** - Result types must be registered in `IdempotencyResultTypeRegistry` for cached replay

## See Also

- HXCS-8624: Resilience patterns (retry, circuit breaker)
- HXCS-8625: Pattern 2 Idempotency implementation
- `openarch-runtime-kv`: KeyValue storage service
