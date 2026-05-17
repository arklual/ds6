package ru.arklual.ds6.cli;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import ru.arklual.ds6.common.Args;

import java.util.Arrays;

@SpringBootApplication
public class CliApplication {

    public static void run(String[] argv) {
        Args args = new Args(argv);
        System.setProperty("ds6.coord.host", args.getOrDefault("coord-host", "localhost"));
        System.setProperty("ds6.coord.port", String.valueOf(args.getInt("coord-port", 18000)));

        String[] shellArgs = Arrays.stream(argv)
                .filter(a -> !a.startsWith("--coord-host") && !a.startsWith("--coord-port"))
                .toArray(String[]::new);

System.setProperty("spring.shell.interactive.enabled",
                shellArgs.length == 0 ? "true" : "false");

        SpringApplication.run(CliApplication.class, shellArgs);
    }

    @Bean
    public CoordClient coordClient() {
        String host = System.getProperty("ds6.coord.host", "localhost");
        int port = Integer.parseInt(System.getProperty("ds6.coord.port", "18000"));
        return new CoordClient(host, port);
    }
}
