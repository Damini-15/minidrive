package com.example.minidrive;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class MinidriveApplication {

	public static void main(String[] args) {
		SpringApplication.run(MinidriveApplication.class, args);
	}

}
