package io.ledgerflow.security;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.*;
import org.springdoc.core.customizers.OpenApiCustomizer;

@Configuration
@Profile("docs & !demo")
@SecurityScheme(name="bearer",type=SecuritySchemeType.HTTP,scheme="bearer",bearerFormat="JWT")
public class LocalDocs {
    @Bean
    OpenApiCustomizer accessRules() {
        return api -> api.getPaths().forEach((path,item)->{
            if (!path.matches("/api/v1/auth/(login|register|refresh)"))
                item.readOperations().forEach(op->op.addSecurityItem(
                    new io.swagger.v3.oas.models.security.SecurityRequirement().addList("bearer")));
        });
    }
}
