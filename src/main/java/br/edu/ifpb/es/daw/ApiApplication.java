package br.edu.ifpb.es.daw;

import br.edu.ifpb.es.daw.filter.JwtAuthenticationFilter;
import br.edu.ifpb.es.daw.security.JwtService;
import br.edu.ifpb.es.daw.storage.ObjectStorageService;
import br.edu.ifpb.es.daw.storage.S3ObjectStorageService;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * API HTTP do marketplace (issue #37).
 *
 * O Spring cuida só do HTTP. Todo acesso ao banco continua passando pelos
 * DAOs JDBC e pelo TransactionalDataAccess, que aplica o contexto de RLS.
 */
@SpringBootApplication
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    @Bean
    public JwtService jwtService() {
        return JwtService.doAmbiente();
    }

    /**
     * Object store das imagens (issue #41), configurado por S3_*. A propriedade
     * s3.bucket só existe para os testes apontarem para o bucket de testes.
     */
    @Bean
    public ObjectStorageService objectStorageService(@Value("${s3.bucket:}") String bucket) {
        return S3ObjectStorageService.doAmbiente(bucket);
    }

    /** Primeiro filtro da cadeia: nada chega a um controller sem passar por ele. */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtAuthenticationFilter(JwtService jwtService) {
        FilterRegistrationBean<JwtAuthenticationFilter> registro =
                new FilterRegistrationBean<>(new JwtAuthenticationFilter(jwtService));
        registro.addUrlPatterns("/*");
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registro;
    }

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("Marketplace BD2 - JDBC + RLS")
                        .description("API HTTP sobre DAOs JDBC com Row Level Security no PostgreSQL")
                        .version("1.0"))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
