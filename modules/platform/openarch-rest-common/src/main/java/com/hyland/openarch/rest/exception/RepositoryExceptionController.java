/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.exception;

import static jakarta.servlet.http.HttpServletResponse.SC_SERVICE_UNAVAILABLE;
import static jakarta.ws.rs.core.HttpHeaders.LOCATION;
import static jakarta.ws.rs.core.HttpHeaders.RETRY_AFTER;

import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.transaction.xa.XAException;

import com.flipkart.zjsonpatch.JsonPatchApplicationException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.WebApplicationException;
import org.apache.commons.lang3.StringUtils;
import com.hyland.openarch.common.RetryAfterHint;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.RenditionException;
import com.hyland.openarch.ecm.core.schema.validation.ValidationException;
import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.validation.io.ValidationErrorDTO;
import com.hyland.openarch.runtime.transaction.TransactionRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseEntity.BodyBuilder;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MultipartException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

@ControllerAdvice
public class RepositoryExceptionController {

    private static final String CONSTRAINT_VIOLATION_SEPARATOR = ": ";

    private static final Logger log = LoggerFactory.getLogger(RepositoryExceptionController.class);

    private static final String RETRY_AFTER_DEFAULT_DELAY = "2"; // 2s

    @Value("${nuxeo.rest.error.stack.show:false}")
    private boolean showStackTrace;

    private final Supplier<UserManager> users;

    @Autowired
    public RepositoryExceptionController(ObjectProvider<UserManager> users) {
        this.users = users::getIfAvailable;
    }

    RepositoryErrorResponse createErrorResponse(int statusCode, Throwable cause) {
        // Jackson 3 appends source location to getMessage(); prefer the original message to keep responses clean.
        String message = (cause instanceof JacksonException je) ? je.getOriginalMessage() : cause.getMessage();
        if (statusCode == HttpStatus.INTERNAL_SERVER_ERROR.value()) {
            message = HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase();
        }
        return createErrorResponse(statusCode, message, cause);
    }

    RepositoryErrorResponse createErrorResponse(int status, String message, Throwable cause) {
        StackTraceElement[] stackTrace = null;
        Throwable exception = null;
        if (showStackTrace) {
            stackTrace = cause.getStackTrace();
            exception = cause;
        }
        String causeMessage = cause.toString();
        if (status == HttpStatus.INTERNAL_SERVER_ERROR.value() || status == HttpStatus.NOT_IMPLEMENTED.value()) {
            log.error(causeMessage, cause);
        } else {
            log.warn(causeMessage, cause);
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String userId = authentication == null ? null : authentication.getName();
        UserManager userManager = getUserManager();
        RepositoryPrincipal principal = (StringUtils.isNotEmpty(userId) && userManager != null) ? userManager.getPrincipal(userId) : null;
        LoggingEventBuilder statusLog = log.atInfo();
        if (principal != null){
            String userGroups = principal.getAllGroups() != null ? StringUtils.join(principal.getAllGroups(), ";") : StringUtils.EMPTY;
            statusLog = statusLog.addKeyValue("userId", principal.getId())
                               .addKeyValue("userGroups", userGroups)
                               .addKeyValue("isAdmin", principal.isAdministrator());
        }
        statusLog.log("STATUS is {} | {}", status, message);
        return new RepositoryErrorResponse("exception", status, message, stackTrace, exception);
    }

    protected <T> ResponseEntity<T> createResponseEntity(int status, T error) {
        return createResponseEntity(status, error, null);
    }

    protected <T> ResponseEntity<T> createResponseEntity(int status, T error, Throwable cause) {
        BodyBuilder builder = ResponseEntity.status(status);
        if (status == SC_SERVICE_UNAVAILABLE) {
            builder.header(RETRY_AFTER, getRetryAfterDelay(cause));
        }
        return builder.body(error);
    }

    private static String getRetryAfterDelay(Throwable cause) {
        return (cause instanceof RetryAfterHint hint) ? Integer.toString(hint.getRetryAfterSeconds())
                : RETRY_AFTER_DEFAULT_DELAY;
    }

    protected ResponseEntity<RepositoryErrorResponse> createRepositoryErrorResponseResponseEntity(int status, String message,
                                                                                            Throwable cause) {
        return createResponseEntity(status, createErrorResponse(status, message, cause), cause);
    }

    protected ResponseEntity<RepositoryErrorResponse> createRepositoryErrorResponseResponseEntity(int status, Throwable cause) {
        return createResponseEntity(status, createErrorResponse(status, cause), cause);
    }

    protected ResponseEntity<RepositoryErrorResponse> handleRepositoryException(RepositoryException exception) {
        return createRepositoryErrorResponseResponseEntity(exception.getStatusCode(), exception);
    }

    protected ResponseEntity<Map<String, List<ValidationErrorDTO>>> handleValidationException(ValidationException ve) {
        Map<String, List<ValidationErrorDTO>> errors = new HashMap<>();
        errors.put("errors", toValidationErrorDTOList(ve, ValidationViolation.Type.ERROR));
        if (ve.getReport().asList().stream().anyMatch(vv -> vv.getType() == ValidationViolation.Type.WARNING)) {
            errors.put("warnings", toValidationErrorDTOList(ve, ValidationViolation.Type.WARNING));
        }
        return createResponseEntity(ve.getStatusCode(), errors);
    }

    private List<ValidationErrorDTO> toValidationErrorDTOList(ValidationException ve, ValidationViolation.Type type) {
        return ve.getReport().asList().stream().filter(e -> e.getType() == type).map(ValidationErrorDTO::new).toList();
    }

    @ExceptionHandler(value = InvalidFormatException.class)
    public ResponseEntity<RepositoryErrorResponse> handleInvalidFormatException(InvalidFormatException exception) {
        int status = HttpStatus.BAD_REQUEST.value();
        if (exception.getCause() instanceof DateTimeParseException) {
            String messageFormat = "Invalid date format for '%s' date";
            var exceptionPath = exception.getPath();
            String fieldName = exceptionPath.get(exceptionPath.size() - 1).getPropertyName();
            return createRepositoryErrorResponseResponseEntity(status, messageFormat.formatted(fieldName),
                    exception.getCause());
        }
        return createRepositoryErrorResponseResponseEntity(status, exception);
    }

    @ExceptionHandler(value = JsonPatchApplicationException.class)
    public ResponseEntity<RepositoryErrorResponse> handleJsonPatchApplicationException(JsonPatchApplicationException cause) {
        return createRepositoryErrorResponseResponseEntity(HttpStatus.BAD_REQUEST.value(), cause.getMessage(), cause);
    }

    @ExceptionHandler(value = HttpMessageConversionException.class)
    public ResponseEntity<RepositoryErrorResponse> handleHttpMessageConversionException(
            HttpMessageConversionException cause) {
        Throwable parseFailure = cause.getCause();
        if (parseFailure == null) {
            // Nothing was parsed, so there is no cause to classify. Spring rejects a request that omits a body
            // it requires -- or sends the JSON literal null -- in the argument resolver, before any converter
            // runs. Reading this absent cause is what made the advice itself throw (HXCS-8835); the message is
            // fixed here because Spring's own names the handler method, which tells a caller nothing.
            if (cause instanceof HttpMessageNotReadableException) {
                return createRepositoryErrorResponseResponseEntity(HttpStatus.BAD_REQUEST.value(),
                        "Required request body is missing", cause);
            }
            // Not about reading the request -- a response the converters cannot write -- so it is ours.
            return createRepositoryErrorResponseResponseEntity(HttpStatus.INTERNAL_SERVER_ERROR.value(), cause);
        }
        int status = getStatusCode(parseFailure);
        if (parseFailure instanceof InvalidFormatException ife) {
            return handleInvalidFormatException(ife);
        }
        // Covers both databind failures and stream-level parse errors (e.g. malformed JSON / illegal control
        // characters), which are JacksonExceptions but not DatabindExceptions.
        if (parseFailure instanceof JacksonException jme) {
            if (parseFailure instanceof UnrecognizedPropertyException upe) {
                return createRepositoryErrorResponseResponseEntity(HttpStatus.UNPROCESSABLE_ENTITY.value(), upe.getMessage(), upe);
            }
            return createRepositoryErrorResponseResponseEntity(status, "Invalid input", jme);
        }
        return createRepositoryErrorResponseResponseEntity(status, cause);
    }

    /**
     * Spring collapses every multipart failure that is not a size limit into one {@link MultipartException}:
     * a {@code Content-Type} with no usable {@code boundary}, but equally a container I/O error, a full temp
     * store, or an internal fault in the parser. The exception cannot tell them apart -- it wraps whatever
     * {@code request.getParts()} threw -- so the request does.
     * <p>
     * A multipart body is unparseable by definition when the header declares no boundary to split it on, and
     * that is the caller's mistake: 400. Anything else is this server's until shown otherwise, so it keeps 500,
     * where the message is replaced and the cause is logged at ERROR.
     */
    @ExceptionHandler(value = MultipartException.class)
    public ResponseEntity<RepositoryErrorResponse> handleMultipartException(MultipartException cause,
                                                                            HttpServletRequest request) {
        if (cause instanceof ErrorResponse) {
            // The subclasses Spring classifies itself keep their own status, MaxUploadSizeExceededException's
            // 413 above all. getStatusCode already reads it, so the rule is not restated here.
            return createRepositoryErrorResponseResponseEntity(getStatusCode(cause), cause);
        }
        int status = isUnparseableByItsOwnHeader(request) ? HttpStatus.BAD_REQUEST.value()
                : HttpStatus.INTERNAL_SERVER_ERROR.value();
        return createRepositoryErrorResponseResponseEntity(status, cause);
    }

    /**
     * @return {@code true} if the request's own {@code Content-Type} is what makes its body unparseable: no
     *         {@code boundary} parameter, an empty one, or a header too malformed to read. Absent a content
     *         type there is nothing to attribute the failure to, so the caller is not blamed for it.
     */
    private static boolean isUnparseableByItsOwnHeader(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (contentType == null) {
            return false;
        }
        try {
            return StringUtils.isBlank(MediaType.parseMediaType(contentType).getParameter("boundary"));
        } catch (InvalidMediaTypeException _) {
            return true;
        }
    }

    @ExceptionHandler(value = TransactionRuntimeException.class)
    public ResponseEntity<RepositoryErrorResponse> handleTransactionRuntimeException(TransactionRuntimeException cause) {
        if (hasTransientXaFailure(cause)) {
            return createRepositoryErrorResponseResponseEntity(SC_SERVICE_UNAVAILABLE, cause.getMessage(), cause);
        }
        return createRepositoryErrorResponseResponseEntity(HttpStatus.INTERNAL_SERVER_ERROR.value(), cause.getMessage(),
                cause);
    }

    @ExceptionHandler(value = RenditionException.class)
    public ResponseEntity<RepositoryErrorResponse> handleRenditionException(RenditionException cause) {
        return createRepositoryErrorResponseResponseEntity(cause.getStatusCode(), cause);
    }

    @ExceptionHandler(value = AccessDeniedException.class)
    public ResponseEntity<RepositoryErrorResponse> handleAccessDeniedException(AccessDeniedException cause) {
        return createRepositoryErrorResponseResponseEntity(HttpStatus.UNAUTHORIZED.value(), cause.getMessage(), cause);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<RepositoryErrorResponse> handleConstraintViolationException(ConstraintViolationException cause) {
        String message = cause.getMessage();
        if (message != null && message.indexOf(CONSTRAINT_VIOLATION_SEPARATOR) >= 1) {
            message = message.split(CONSTRAINT_VIOLATION_SEPARATOR)[1];
        }
        return createRepositoryErrorResponseResponseEntity(HttpStatus.BAD_REQUEST.value(), message, cause);
    }

    @ExceptionHandler(UnsupportedOperationException.class)
    public ResponseEntity<RepositoryErrorResponse> handleUnsupportedOperationException(UnsupportedOperationException cause) {
        return createRepositoryErrorResponseResponseEntity(HttpStatus.NOT_IMPLEMENTED.value(), HttpStatus.NOT_IMPLEMENTED.getReasonPhrase(), cause);
    }

    /**
     * Not an error: the request is accepted but not served, the client polls the upload, then sends it again. Still
     * resolved from an exception, so the request transaction is rolled back.
     */
    @ExceptionHandler(value = UploadNotReadyException.class)
    public ResponseEntity<UploadNotReadyResponse> handleUploadNotReadyException(UploadNotReadyException cause) {
        log.debug(cause.getMessage());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                             .header(LOCATION, cause.getLocation())
                             .header(RETRY_AFTER, getRetryAfterDelay(cause))
                             .body(new UploadNotReadyResponse(cause.getUploadId(), cause.getUploadStatus()));
    }

    @ExceptionHandler(value = Throwable.class)
    public ResponseEntity<?> handleThrowable(Throwable cause) { // NOSONAR
        if (cause instanceof ValidationException ve) {
            // ExceptionHandler cannot handle interfaces, so we need to handle it here
            return handleValidationException(ve);
        }
        if (cause instanceof RepositoryException ne) {
            // Because ValidationExceptions are not always RepositoryExceptions, we need to handle both as Throwable
            return handleRepositoryException(ne);
        }
        int statusCode = getStatusCode(cause);
        return createRepositoryErrorResponseResponseEntity(statusCode, cause);
    }

    protected static int getStatusCode(Throwable t) {
        if (t instanceof ErrorResponse e) {
            return e.getStatusCode().value();
        } else if (t instanceof WebApplicationException e) {
            return e.getResponse().getStatus();
        } else if (t instanceof XAException e && e.errorCode == XAException.XA_RBTRANSIENT) {
            return SC_SERVICE_UNAVAILABLE;
        } else if (t instanceof SecurityException) {
            return HttpStatus.FORBIDDEN.value();
        } else if (t instanceof IllegalArgumentException || t instanceof JacksonException) {
            return HttpStatus.BAD_REQUEST.value();
        } else if (t instanceof DateTimeParseException) {
            return HttpStatus.BAD_REQUEST.value();
        }

        Throwable cause = t.getCause();
        if (cause == null || t == cause) {
            return HttpStatus.INTERNAL_SERVER_ERROR.value();
        }
        return getStatusCode(cause);
    }

    private static boolean hasTransientXaFailure(Throwable cause) {
        for (Throwable current = cause; current != null; current = current.getCause()) {
            if (current instanceof XAException xaException
                    && xaException.errorCode == XAException.XA_RBTRANSIENT) {
                return true;
            }
        }
        return false;
    }

    protected UserManager getUserManager() {
        return users.get();
    }
}
