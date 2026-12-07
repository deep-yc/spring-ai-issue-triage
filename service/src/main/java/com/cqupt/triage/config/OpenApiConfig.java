package com.cqupt.triage.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI 元信息。UI 在 /swagger-ui.html，JSON 在 /api-docs。 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI triageOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Issue Triage Service")
                .version("0.1.0")
                .description("""
                        Classify a GitHub issue (bug / enhancement / documentation / question) and
                        retrieve the most similar historical issues from a 3027-issue corpus.

                        Built over the spring-projects/spring-ai issue corpus. Type classification
                        reaches macro-F1 0.887 on a temporally held-out split; near-duplicate
                        retrieval reaches Recall@5 0.941.
                        """)
                .license(new License().name("MIT")));
    }
}
