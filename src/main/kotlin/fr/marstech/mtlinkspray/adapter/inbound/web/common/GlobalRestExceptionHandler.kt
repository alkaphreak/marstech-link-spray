package fr.marstech.mtlinkspray.adapter.inbound.web.common
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ViewNameEnum.ERROR
import fr.marstech.mtlinkspray.domain.shared.PayloadTooLargeException
import fr.marstech.mtlinkspray.domain.shared.BusyException
import fr.marstech.mtlinkspray.domain.shared.ConflictException
import fr.marstech.mtlinkspray.domain.shared.ForbiddenException
import fr.marstech.mtlinkspray.domain.shared.QuotaExceededException
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.ConstraintViolationException
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatus.*
import org.springframework.http.MediaType.TEXT_HTML_VALUE
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.BindException
import org.springframework.validation.method.MethodValidationException
import org.springframework.validation.method.MethodValidationResult
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.accept.InvalidApiVersionException
import org.springframework.web.accept.MissingApiVersionException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.beans.TypeMismatchException
import org.springframework.beans.factory.annotation.Value
import org.springframework.util.unit.DataSize
import org.springframework.core.convert.ConversionFailedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.resource.NoResourceFoundException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.multipart.support.MissingServletRequestPartException
import org.slf4j.LoggerFactory
import org.springframework.web.util.DisconnectedClientHelper

private const val VALIDATION_FAILED = "Validation Failed"

// A 500 body never carries the exception message: it can expose class and constructor internals (MLS-282)
private const val INTERNAL_ERROR_MESSAGE = "Internal server error"

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
class GlobalRestExceptionHandler(
    @Value("\${spring.servlet.multipart.max-file-size:25MB}") private val maxFileSize: DataSize = DataSize.ofMegabytes(25),
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleMethodArgumentTypeMismatch(
        e: MethodArgumentTypeMismatchException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(TypeMismatchException::class)
    fun handleTypeMismatch(
        e: TypeMismatchException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message ?: "Type mismatch",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(ConversionFailedException::class)
    fun handleConversionFailed(
        e: ConversionFailedException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message ?: "Conversion failed",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(RuntimeException::class)
    fun handleRuntimeException(
        ex: RuntimeException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        log.error("Unhandled error on {}", request.getDescription(false), ex)
        val errorResponse = ErrorResponse.from(
            status = INTERNAL_SERVER_ERROR.value(),
            error = "Internal Server Error",
            message = INTERNAL_ERROR_MESSAGE,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, INTERNAL_SERVER_ERROR)
    }

    @ExceptionHandler(Exception::class)
    fun handleException(
        e: Exception,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        // Spring MVC's own exceptions (415, 405, 406, ...) carry their status: keep it instead
        // of turning a client error into a 500
        val springError = e as? org.springframework.web.ErrorResponse
        val status = springError?.statusCode?.let { HttpStatus.resolve(it.value()) } ?: INTERNAL_SERVER_ERROR
        val serverError = status.is5xxServerError
        // A client that hung up mid-response is not a server fault: no stack trace for it
        if (serverError && !DisconnectedClientHelper.isClientDisconnectedException(e)) {
            log.error("Unhandled error on {}", request.getDescription(false), e)
        }
        val errorResponse = ErrorResponse.from(
            status = status.value(),
            error = status.reasonPhrase,
            message = if (serverError) INTERNAL_ERROR_MESSAGE else e.message ?: "An unexpected error occurred",
            path = request.getDescription(false).removePrefix("uri=")
        )
        // Keep the framework's headers, e.g. Allow on a 405
        return ResponseEntity(errorResponse, springError?.headers, status)
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(
        e: IllegalArgumentException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message ?: "Invalid argument",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(DuplicateKeyException::class)
    fun handleConflict(
        e: DuplicateKeyException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = CONFLICT.value(),
            error = "Conflict",
            message = e.message ?: "Resource already exists",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, CONFLICT)
    }

    @ExceptionHandler(NoSuchElementException::class)
    fun handleNotFound(
        e: NoSuchElementException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = NOT_FOUND.value(),
            error = "Not Found",
            message = e.message ?: "Resource not found",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, NOT_FOUND)
    }

    // A browser asking for an unknown short link, paste, dashboard or path gets the error page with
    // a 404, not raw JSON (MLS-274); API clients (Accept */* or application/json) keep the JSON handlers
    @ExceptionHandler(NoSuchElementException::class, NoResourceFoundException::class, produces = [TEXT_HTML_VALUE])
    fun handleNotFoundPage(e: Exception): ModelAndView =
        ModelAndView(ERROR.viewName, NOT_FOUND)
            .addObject("viewNameEnum", ERROR)
            .addObject("errorMessage", if (e is NoSuchElementException) e.message else null)

    // Same exception twice, as for the 404 pair above: API clients (Accept */* or JSON) keep the JSON
    // body, a browser posting a form past its rate limit gets the error page; both carry Retry-After (MLS-161)
    @ExceptionHandler(QuotaExceededException::class)
    fun handleQuotaExceeded(e: QuotaExceededException, request: WebRequest): ResponseEntity<ErrorResponse> =
        domainError(TOO_MANY_REQUESTS, e, request, HttpHeaders().apply { set(HttpHeaders.RETRY_AFTER, e.retryAfterSeconds.toString()) })

    // A browser form refused by a domain rule (taken namespace, replayed API key regeneration) gets the
    // error page with a 400, not raw JSON (MLS-285); API clients keep the JSON handler
    @ExceptionHandler(IllegalArgumentException::class, produces = [TEXT_HTML_VALUE])
    fun handleIllegalArgumentPage(e: IllegalArgumentException): ModelAndView =
        ModelAndView(ERROR.viewName, BAD_REQUEST)
            .addObject("viewNameEnum", ERROR)
            .addObject("errorMessage", e.message)

    @ExceptionHandler(QuotaExceededException::class, produces = [TEXT_HTML_VALUE])
    fun handleQuotaExceededPage(e: QuotaExceededException, response: HttpServletResponse): ModelAndView {
        response.setHeader(HttpHeaders.RETRY_AFTER, e.retryAfterSeconds.toString())
        return ModelAndView(ERROR.viewName, TOO_MANY_REQUESTS)
            .addObject("viewNameEnum", ERROR)
            .addObject("errorMessage", e.message)
    }

    @ExceptionHandler(ForbiddenException::class)
    fun handleForbidden(e: ForbiddenException, request: WebRequest) = domainError(FORBIDDEN, e, request)

    // Any 403 asked by a browser (a form posting a malware URL, MLS-120) gets the error page; API clients keep the JSON
    @ExceptionHandler(ForbiddenException::class, produces = [TEXT_HTML_VALUE])
    fun handleForbiddenPage(e: ForbiddenException): ModelAndView =
        ModelAndView(ERROR.viewName, FORBIDDEN)
            .addObject("viewNameEnum", ERROR)
            .addObject("errorMessage", e.message)

    @ExceptionHandler(ApiKeyRequiredException::class)
    fun handleApiKeyRequired(e: ApiKeyRequiredException, request: WebRequest) = handleUnauthorized(e, request)

    // A browser form without an API key (MLS-292) gets the error page pointing to /api-key; API clients keep the JSON
    @ExceptionHandler(ApiKeyRequiredException::class, produces = [TEXT_HTML_VALUE])
    fun handleApiKeyRequiredPage(e: ApiKeyRequiredException): ModelAndView =
        ModelAndView(ERROR.viewName, UNAUTHORIZED)
            .addObject("viewNameEnum", ERROR)
            .addObject("errorMessage", "${e.message}: enter your API key on /api-key")

    @ExceptionHandler(ConflictException::class)
    fun handleDomainConflict(e: ConflictException, request: WebRequest) = domainError(CONFLICT, e, request)

    @ExceptionHandler(BusyException::class)
    fun handleBusy(e: BusyException, request: WebRequest) = domainError(SERVICE_UNAVAILABLE, e, request)

    // Same body as the former ResponseStatusException path: the status reason phrase and the domain message
    private fun domainError(status: HttpStatus, e: RuntimeException, request: WebRequest, headers: HttpHeaders? = null) =
        ResponseEntity(
            ErrorResponse.from(
                status = status.value(),
                error = status.reasonPhrase,
                message = e.message ?: status.reasonPhrase,
                path = request.getDescription(false).removePrefix("uri="),
            ),
            headers,
            status,
        )

    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNoResourceFound(
        e: NoResourceFoundException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = NOT_FOUND.value(),
            error = "Not Found",
            message = "The requested resource does not exist",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, NOT_FOUND)
    }

    @ExceptionHandler(PayloadTooLargeException::class)
    fun handlePayloadTooLarge(
        e: PayloadTooLargeException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = CONTENT_TOO_LARGE.value(),
            error = "Content Too Large",
            message = e.message ?: "Request body too large",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, CONTENT_TOO_LARGE)
    }

    @ExceptionHandler(IllegalAccessException::class)
    fun handleUnauthorized(
        e: IllegalAccessException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = UNAUTHORIZED.value(),
            error = "Unauthorized",
            message = e.message ?: "Access denied",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, UNAUTHORIZED)
    }

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun handleMissingParameter(
        e: MissingServletRequestParameterException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    // Unsupported or malformed API version (MLS-137); NotAcceptableApiVersionException is a subclass
    @ExceptionHandler(InvalidApiVersionException::class, MissingApiVersionException::class)
    fun handleApiVersion(
        e: ResponseStatusException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.reason ?: "Invalid API version",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    // An adapter's own status (503 storage not configured), which the RuntimeException
    // handler would otherwise turn into a 500
    @ExceptionHandler(ResponseStatusException::class)
    fun handleResponseStatus(
        e: ResponseStatusException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val status = HttpStatus.resolve(e.statusCode.value()) ?: INTERNAL_SERVER_ERROR
        val errorResponse = ErrorResponse.from(
            status = status.value(),
            error = status.reasonPhrase,
            message = e.reason ?: status.reasonPhrase,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, e.headers, status)
    }

    @ExceptionHandler(ConstraintViolationException::class)
    fun handleValidationException(
        e: ConstraintViolationException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = e.constraintViolations.map { violation ->
            FieldError(
                field = violation.propertyPath.toString(),
                rejectedValue = violation.invalidValue,
                message = violation.message
            )
        }

        val errorResponse = ErrorResponse.withFieldErrors(
            status = BAD_REQUEST.value(),
            error = VALIDATION_FAILED,
            message = "Constraint violation",
            fieldErrors = fieldErrors,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    // Constraints on @RequestParam/@PathVariable: MethodValidationException from the @Validated proxy
    // (ValidationConfig adapts constraint violations), HandlerMethodValidationException from Spring MVC
    @ExceptionHandler(MethodValidationException::class, HandlerMethodValidationException::class)
    fun handleMethodValidation(
        e: MethodValidationResult,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = e.parameterValidationResults.flatMap { result ->
            // Report the name the client sent (e.g. "url"), not the Kotlin parameter name
            val field = result.methodParameter.getParameterAnnotation(RequestParam::class.java)
                ?.name?.ifEmpty { null } ?: result.methodParameter.parameterName ?: "argument"
            result.resolvableErrors.map { error ->
                FieldError(
                    field = field,
                    rejectedValue = result.argument,
                    message = error.defaultMessage ?: "Validation failed"
                )
            }
        }

        val errorResponse = ErrorResponse.withFieldErrors(
            status = BAD_REQUEST.value(),
            error = VALIDATION_FAILED,
            message = "Invalid request parameters",
            fieldErrors = fieldErrors,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleMethodArgumentNotValid(
        e: MethodArgumentNotValidException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = e.bindingResult.fieldErrors.map { fieldError ->
            FieldError(
                field = fieldError.field,
                rejectedValue = fieldError.rejectedValue,
                message = fieldError.defaultMessage ?: "Validation failed"
            )
        }

        val errorResponse = ErrorResponse.withFieldErrors(
            status = BAD_REQUEST.value(),
            error = VALIDATION_FAILED,
            message = "Invalid request data",
            fieldErrors = fieldErrors,
            path = request.getDescription(false).removePrefix("uri=")
        )

        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(BindException::class)
    fun handleBindException(
        e: BindException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = e.fieldErrors.map { fieldError ->
            FieldError(
                field = fieldError.field,
                rejectedValue = fieldError.rejectedValue,
                message = fieldError.defaultMessage ?: "Binding failed"
            )
        }

        val errorResponse = ErrorResponse.withFieldErrors(
            status = BAD_REQUEST.value(),
            error = "Binding Failed",
            message = "Invalid request data",
            fieldErrors = fieldErrors,
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    // Whole megabytes read as "25 MB"; any other limit is given in exact bytes rather than truncated.
    private val uploadLimit = maxFileSize.toBytes().let { bytes ->
        if (bytes % (1024 * 1024) == 0L) "${bytes / (1024 * 1024)} MB" else "$bytes bytes"
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSizeExceeded(
        e: MaxUploadSizeExceededException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = CONTENT_TOO_LARGE.value(),
            error = "Content Too Large",
            message = "File exceeds the maximum upload size of $uploadLimit",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, CONTENT_TOO_LARGE)
    }

    @ExceptionHandler(MultipartException::class, MissingServletRequestPartException::class)
    fun handleMultipart(
        e: Exception,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message ?: "Invalid multipart request",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleJsonParseException(
        e: HttpMessageNotReadableException,
        request: WebRequest
    ): ResponseEntity<ErrorResponse> {
        // A chunked JSON body cut by JsonBodySizeLimitFilter mid-parse reaches here wrapped by Jackson (MLS-272)
        (e.rootCause as? PayloadTooLargeException)?.let { return handlePayloadTooLarge(it, request) }
        val errorResponse = ErrorResponse.from(
            status = BAD_REQUEST.value(),
            error = "Bad Request",
            message = e.message ?: "Malformed JSON request",
            path = request.getDescription(false).removePrefix("uri=")
        )
        return ResponseEntity(errorResponse, BAD_REQUEST)
    }
}