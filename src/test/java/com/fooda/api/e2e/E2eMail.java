package com.fooda.api.e2e;

import com.fooda.api.support.CapturingEmailSender;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the log mail sender so e2e tests can read verification and reset tokens. */
@TestConfiguration(proxyBeanMethods = false)
class E2eMail {
    @Bean
    @Primary
    CapturingEmailSender capturingEmailSender() {
        return new CapturingEmailSender();
    }
}
