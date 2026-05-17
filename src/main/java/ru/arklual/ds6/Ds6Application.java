package ru.arklual.ds6;

import ru.arklual.ds6.cli.CliApplication;
import ru.arklual.ds6.coordinator.CoordinatorApplication;
import ru.arklual.ds6.participant.ParticipantApplication;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;

public final class Ds6Application {

private static final Map<String, Consumer<String[]>> MODES = Map.of(
            "coordinator", CoordinatorApplication::run,
            "participant", ParticipantApplication::run,
            "cli",         CliApplication::run);

    private Ds6Application() { }

    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            System.exit(1);
        }
        Consumer<String[]> strategy = MODES.get(args[0]);
        if (strategy == null) {
            System.err.println("Unknown mode: " + args[0]);
            printUsage();
            System.exit(1);
        }
        strategy.accept(Arrays.copyOfRange(args, 1, args.length));
    }

    private static void printUsage() {
        System.err.println("""
                Usage: java -jar ds6.jar <mode> [args...]
                  modes:
                    coordinator --port=<p> --data-dir=<d> --shards=<id1=host:port,id2=host:port,...>
                    participant --id=<shardId> --port=<p> --data-dir=<d> --coord-host=<h> --coord-port=<p>
                    cli         --coord-host=<h> --coord-port=<p>
                """);
    }
}
