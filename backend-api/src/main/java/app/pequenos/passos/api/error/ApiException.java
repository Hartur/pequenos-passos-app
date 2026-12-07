package app.pequenos.passos.api.error;

import org.springframework.http.HttpStatusCode;
import java.util.Map;

public class ApiException extends RuntimeException {

    private final HttpStatusCode status;
    private final String code;
    private final Map<String, Object> properties;

    public ApiException(HttpStatusCode status, String code, String detail) {
        this(status, code, detail, Map.of());
    }

    public ApiException(HttpStatusCode status, String code, String detail, Map<String, Object> properties) {
        super(detail);
        this.status = status;
        this.code = code;
        this.properties = Map.copyOf(properties);
    }

    public HttpStatusCode getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }
}
