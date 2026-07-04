package com.example.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@ConfigurationPropertiesScan 
@SpringBootApplication
public class PhotoboothApplication {

	public static void main(String[] args) {
		SpringApplication.run(PhotoboothApplication.class, args);
	}

}
