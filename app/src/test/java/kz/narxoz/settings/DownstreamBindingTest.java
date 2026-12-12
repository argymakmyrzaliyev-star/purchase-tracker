package kz.narxoz.settings;

import kz.narxoz.purchase.client.DownstreamProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(classes = DownstreamBindingTest.Settings.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "APP_DOWNSTREAM_BASEURL=http://localhost:9090")
@ActiveProfiles("dev")
class DownstreamBindingTest {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(DownstreamProperties.class)
    static class Settings {}

    @Test
    void bindsDevSettingsWithoutOpeningAnySocket(@Autowired DownstreamProperties properties) {
        assertEquals("localhost", properties.baseUrl().getHost());
        assertEquals(9090, properties.baseUrl().getPort());
        assertEquals(Duration.ofSeconds(2), properties.timeout());
    }
}
