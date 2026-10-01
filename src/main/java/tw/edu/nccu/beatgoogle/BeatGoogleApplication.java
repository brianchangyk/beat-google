package tw.edu.nccu.beatgoogle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Starts the BeatGoogle web application. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BeatGoogleApplication {

    public static void main(String[] args) {
        SpringApplication.run(BeatGoogleApplication.class, args);
    }
}
