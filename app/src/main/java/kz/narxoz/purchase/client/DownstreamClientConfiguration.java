package kz.narxoz.purchase.client;

import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DownstreamProperties.class)
public class DownstreamClientConfiguration {
    @Bean
    RestClient downstreamClient(RestClient.Builder builder, DownstreamProperties properties) {
        return downstream(builder, properties);
    }

    public static RestClient downstream(RestClient.Builder builder, DownstreamProperties properties) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.timeout());
        requests.setReadTimeout(properties.timeout());
        return builder.baseUrl(properties.baseUrl().toString()).requestFactory(requests)
                .requestInterceptor((request, body, execution) -> {
                    String id = MDC.get("correlationId");
                    if (id != null) request.getHeaders().set("X-Correlation-Id", id);
                    return execution.execute(request, body);
                }).build();
    }
}
