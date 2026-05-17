package ru.arklual.ds6.participant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import ru.arklual.ds6.common.Args;
import ru.arklual.ds6.network.CrashController;
import ru.arklual.ds6.network.DelayController;
import ru.arklual.ds6.network.TcpServer;
import ru.arklual.ds6.wal.DurableLog;
import ru.arklual.ds6.wal.FileDurableLog;

import java.nio.file.Path;
import java.nio.file.Paths;

@SpringBootApplication(
        scanBasePackages = "ru.arklual.ds6",
        excludeName = {
            "org.springframework.shell.boot.SpringShellAutoConfiguration",
            "org.springframework.shell.boot.ShellRunnerAutoConfiguration",
            "org.springframework.shell.boot.ApplicationRunnerAutoConfiguration",
            "org.springframework.shell.boot.CommandCatalogAutoConfiguration",
            "org.springframework.shell.boot.JLineAutoConfiguration",
            "org.springframework.shell.boot.JLineShellAutoConfiguration",
            "org.springframework.shell.boot.LineReaderAutoConfiguration",
            "org.springframework.shell.boot.CompleterAutoConfiguration",
            "org.springframework.shell.boot.UserConfigAutoConfiguration",
            "org.springframework.shell.boot.ParameterResolverAutoConfiguration",
            "org.springframework.shell.boot.StandardAPIAutoConfiguration",
            "org.springframework.shell.boot.ThemingAutoConfiguration",
            "org.springframework.shell.boot.StandardCommandsAutoConfiguration",
            "org.springframework.shell.boot.ComponentFlowAutoConfiguration",
            "org.springframework.shell.boot.TerminalUIAutoConfiguration",
            "org.springframework.shell.boot.ShellContextAutoConfiguration",
            "org.springframework.shell.boot.ExitCodeAutoConfiguration"})
@ComponentScan(basePackages = "ru.arklual.ds6", excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX, pattern = "ru\\.arklual\\.ds6\\.(cli|coordinator)\\..*"))
public class ParticipantApplication {

    private static final Logger log = LoggerFactory.getLogger(ParticipantApplication.class);

    public static void run(String[] argv) {
        Args args = new Args(argv);
        System.setProperty("ds6.part.id",                args.require("id"));
        System.setProperty("ds6.part.port",              args.require("port"));
        System.setProperty("ds6.part.data-dir",          args.require("data-dir"));
        System.setProperty("ds6.part.coord-host",        args.getOrDefault("coord-host", "localhost"));
        System.setProperty("ds6.part.coord-port",        args.getOrDefault("coord-port", "18000"));
        System.setProperty("ds6.part.recovery-timeout",  String.valueOf(args.getInt("recovery-timeout", 1000)));
        System.setProperty("ds6.part.recovery-retries",  String.valueOf(args.getInt("recovery-retries", 3)));

        SpringApplication app = new SpringApplication(ParticipantApplication.class);
        app.setBannerMode(Banner.Mode.OFF);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setLogStartupInfo(false);
        ConfigurableApplicationContext ctx = app.run(argv);

        int port = Integer.parseInt(System.getProperty("ds6.part.port"));
        String id = System.getProperty("ds6.part.id");
        Participant participant = ctx.getBean(Participant.class);
        ParticipantHandler handler = ctx.getBean(ParticipantHandler.class);

        TcpServer server = new TcpServer(port, handler::handle);
        server.start();
        Path wal = Paths.get(System.getProperty("ds6.part.data-dir")).resolve(id).resolve("wal.log");
        log.info("Participant {} started on :{}, wal={}", id, port, wal);

        int recoveryTimeout = Integer.parseInt(System.getProperty("ds6.part.recovery-timeout"));
        int recoveryRetries = Integer.parseInt(System.getProperty("ds6.part.recovery-retries"));
        Thread t = new Thread(() -> participant.recoverPreparedTransactions(recoveryTimeout, recoveryRetries),
                "participant-recover-" + id);
        t.setDaemon(true);
        t.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.close(); } catch (Exception ignored) { }
        }, "participant-shutdown"));
    }

    @Bean
    public DurableLog participantWal() {
        String id = System.getProperty("ds6.part.id");
        Path wal = Paths.get(System.getProperty("ds6.part.data-dir")).resolve(id).resolve("wal.log");
        return new FileDurableLog(wal);
    }

    @Bean public CrashController crashController() { return new CrashController(); }
    @Bean public DelayController delayController() { return new DelayController(); }

    @Bean
    public Participant participant(DurableLog wal, CrashController crash, DelayController delays) {
        String id = System.getProperty("ds6.part.id");
        String coordHost = System.getProperty("ds6.part.coord-host");
        int coordPort = Integer.parseInt(System.getProperty("ds6.part.coord-port"));
        Participant p = new Participant(id, wal, crash, delays, coordHost, coordPort);
        p.replay();
        return p;
    }
}
