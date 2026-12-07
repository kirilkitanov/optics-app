package com.opticsappbg.opticsapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;


@SpringBootApplication
@EnableScheduling
public class OpticsAppApplication {

//    public static void main(String[] args) {
//        SpringApplication.run(OpticsAppApplication.class, args);
//    }

    public static void main(String[] args) throws IOException {

        String localAppData = System.getenv("LOCALAPPDATA");

        Path dataDir = (localAppData != null && !localAppData.isBlank())
                ? Paths.get(localAppData, "OpticsApp", "Data")
                : Paths.get(System.getProperty("user.home"),
                "AppData", "Local", "OpticsApp", "Data");

        Files.createDirectories(dataDir);

        System.setProperty(
                "opticsapp.data-dir",
                dataDir.toString().replace('\\', '/')
        );

        SpringApplication.run(OpticsAppApplication.class, args);
    }
}






