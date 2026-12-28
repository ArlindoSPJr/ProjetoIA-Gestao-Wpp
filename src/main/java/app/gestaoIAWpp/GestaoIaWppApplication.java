package app.gestaoIAWpp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class GestaoIaWppApplication {

	public static void main(String[] args) {
		SpringApplication.run(GestaoIaWppApplication.class, args);
	}

}
