package ru.arklual.ds6.coordinator;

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
import java.util.Map;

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
        type = FilterType.REGEX, pattern = "ru\\.arklual\\.ds6\\.(cli|participant)\\..*"))
public class CoordinatorApplication {

    private static final Logger log = LoggerFactory.getLogger(CoordinatorApplication.class);

    public static void run(String[] argv) {
        Args args = new Args(argv);
        System.setProperty("ds6.coord.port",         args.require("port"));
        System.setProperty("ds6.coord.data-dir",     args.require("data-dir"));
        System.setProperty("ds6.coord.shards",       args.require("shards"));
        System.setProperty("ds6.coord.rpc-timeout",  String.valueOf(args.getInt("rpc-timeout", 1500)));
        System.setProperty("ds6.coord.rpc-retries",  String.valueOf(args.getInt("rpc-retries", 3)));

        SpringApplication app = new SpringApplication(CoordinatorApplication.class);
        app.setBannerMode(Banner.Mode.OFF);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setLogStartupInfo(false);
        ConfigurableApplicationContext ctx = app.run(argv);

        int port = Integer.parseInt(System.getProperty("ds6.coord.port"));
        Coordinator coord = ctx.getBean(Coordinator.class);
        CoordinatorHandler handler = ctx.getBean(CoordinatorHandler.class);

        TcpServer server = new TcpServer(port, handler::handle);
        server.start();
        Path wal = Paths.get(System.getProperty("ds6.coord.data-dir")).resolve("coordinator").resolve("wal.log");
        log.info("Coordinator started on :{}, wal={}, shards={}", port, wal, coord.shards().keySet());

        Thread t = new Thread(coord::rollForward, "coord-roll-forward");
        t.setDaemon(true);
        t.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.close(); } catch (Exception ignored) { }
        }, "coordinator-shutdown"));
    }

    @Bean
    public DurableLog coordinatorWal() {
        Path p = Paths.get(System.getProperty("ds6.coord.data-dir")).resolve("coordinator").resolve("wal.log");
        return new FileDurableLog(p);
    }

    @Bean
    public Map<String, ShardAddress> shardAddresses() {
        return ShardAddress.parseMap(System.getProperty("ds6.coord.shards"));
    }

    @Bean public CrashController crashController() { return new CrashController(); }
    @Bean public DelayController delayController() { return new DelayController(); }

    @Bean
    public Coordinator coordinator(DurableLog wal,
                                   Map<String, ShardAddress> shards,
                                   CrashController crash,
                                   DelayController delays) {
        Coordinator c = new Coordinator(wal, shards, crash, delays);
        c.setRpcTimeout(Integer.parseInt(System.getProperty("ds6.coord.rpc-timeout", "1500")));
        c.setRpcRetries(Integer.parseInt(System.getProperty("ds6.coord.rpc-retries", "3")));
        c.replay();
        return c;
    }
}
