package tw.edu.nccu.beatgoogle.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tw.edu.nccu.beatgoogle.search.SearchException;

/** Turns bad input and search problems into {@code {"error": "..."}} with a fitting status, not a stack trace. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    /** Missing key → 503, no searches left → 429, SerpApi failed → 502. */
    @ExceptionHandler(SearchException.class)
    public ResponseEntity<Map<String, String>> searchFailed(SearchException e) {
        HttpStatus status = switch (e.kind()) {
            case NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
            case BUDGET -> HttpStatus.TOO_MANY_REQUESTS;
            case FAILED -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(Map.of("error", e.getMessage()));
    }
}
