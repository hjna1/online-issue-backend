package com.example.issue;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OnlineIssueApplication {

    public static void main(String[] args) {
        SpringApplication.run(OnlineIssueApplication.class, args);
    }
}
