package com.classsync;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ClassSyncApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClassSyncApplication.class, args);
    }
}
