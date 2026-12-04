package com.rms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RecruitmentManagementSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(RecruitmentManagementSystemApplication.class, args);
    }
}
