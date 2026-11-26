package com.fooda.api.config;

import java.lang.reflect.ParameterizedType;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;

import io.swagger.v3.oas.models.responses.ApiResponse;

/**
 * springdoc documents every {@code ResponseEntity} handler as 200, but here they all answer 201 (created, with a
 * body) or 204 (ResponseEntity&lt;Void&gt;). Publishes the status the API really returns.
 */
@Configuration
public class OpenApiStatuses {

    @Bean
    OperationCustomizer realSuccessStatus() {
        return (operation, handler) -> {
            if (!ResponseEntity.class.isAssignableFrom(handler.getMethod().getReturnType())) return operation;
            boolean empty = handler.getMethod().getGenericReturnType() instanceof ParameterizedType p
                    && p.getActualTypeArguments()[0] == Void.class;
            ApiResponse ok = operation.getResponses().remove("200");
            if (ok == null) return operation;
            if (empty) ok.setContent(null);
            operation.getResponses().addApiResponse(empty ? "204" : "201", ok);
            return operation;
        };
    }
}
