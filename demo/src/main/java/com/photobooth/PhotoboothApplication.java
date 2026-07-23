package com.photobooth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@ConfigurationPropertiesScan 
@SpringBootApplication
public class PhotoboothApplication {

	public static void main(String[] args) {
		SpringApplication.run(PhotoboothApplication.class, args);
	}

}
