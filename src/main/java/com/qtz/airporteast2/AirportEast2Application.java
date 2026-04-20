package com.qtz.airporteast2;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AirportEast2Application {

    public static void main(String[] args) {
        SpringApplication.run(AirportEast2Application.class, args);
    }

}
