package org.springframework.social.salesforce.quickstart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Quickstart showing the two ways to use Spring Salesforce:
 *
 * <ul>
 *   <li>{@code /spring-salesforce/**} - the library's own OAuth2 client, no Spring Security needed
 *   <li>{@code /spring-security/**} - Spring Security {@code oauth2Login}, with the library used
 *       only for the API calls
 * </ul>
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
