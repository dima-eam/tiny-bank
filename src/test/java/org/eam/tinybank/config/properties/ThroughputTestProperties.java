package org.eam.tinybank.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.PropertySource;

@PropertySource("classpath:throughput.properties")
@ConfigurationProperties(prefix = "throughput")
@Data
public class ThroughputTestProperties {

    private int profilesCount;
    private int requestsPerSecond;
    private int durationInSeconds;
    private int maxLatencyMs;
    private String baseUrl;
    private String keyStore;
    private String trustStore;
    private String storePassword;
    private String tokenUrl;
    private String clientId;
    private String clientSecret;
    private String username;
    private String password;

}