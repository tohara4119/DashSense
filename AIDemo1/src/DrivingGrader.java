import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Student Driver Grading System - DEMO
 *
 * Usage:  javac DrivingGrader.java
 *         java DrivingGrader [path/to/drive.mp4]
 *
 * HOW IT WORKS
 *   1. A VideoAnalyzer turns a driving video into a list of Observations
 *      (e.g. "at 0:42 car was 8 mph over the limit").
 *   2. The Grader scores each driving category from those observations.
 *   3. A report lists the overall grade, strengths, weaknesses and
 *      timestamped feedback.
 *
 * IMPORTANT: The analyzer included here (SimulatedVideoAnalyzer) generates
 * realistic FAKE observations so the whole pipeline can be demonstrated.
 * A real product would replace it with computer vision (e.g. OpenCV /
 * a YOLO model for signs & vehicles, lane detection, speed from GPS or
 * optical flow). Only that one class needs to change.
 */
public class DrivingGrader {

    // ------------------------------------------------------------------
    // Data model
    // ------------------------------------------------------------------
    enum Category {
        SPEED_CONTROL("Speed limit compliance", 0.25),
        LANE_KEEPING("Lane positioning", 0.25),
        STOP_SIGNS("Stop sign / full stops", 0.20),
        TURN_SIGNALS("Turn signal use", 0.15),
        FOLLOWING_DISTANCE("Following distance", 0.15);

        final String label;
        final double weight;

        Category(String label, double weight) {
            this.label = label;
            this.weight = weight;
        }
    }

    /** One thing noticed in the video. severity: 0 = perfect, 1 = very bad. */
    record Observation(double timeSec, Category category, double severity, String message) {
        boolean isViolation() {
            return severity > 0.05;
        }
    }

    interface VideoAnalyzer {
        List<Observation> analyze(Path video);
    }

    // ------------------------------------------------------------------
    // Simulated analyzer (replace with real computer vision)
    // ------------------------------------------------------------------
    static class SimulatedVideoAnalyzer implements VideoAnalyzer {
        @Override
        public List<Observation> analyze(Path video) {
            // Seed from the file name so the same video always gets the same result.
            Random rnd = new Random(video.getFileName().toString().hashCode());

            // Give each "driver" a personality so reports differ between videos.
            double speedBias = rnd.nextDouble() * 9 - 2;        // mph over/under limit on average
            double driftTendency = 0.15 + rnd.nextDouble() * 0.5; // meters of lane wander
            double rollingStopChance = rnd.nextDouble() * 0.6;
            double signalForgetChance = rnd.nextDouble() * 0.5;
            double tailgateBias = rnd.nextDouble() * 1.2;        // seconds shorter than ideal

            List<Observation> obs = new ArrayList<>();
            int durationSec = 300;

            // Speed + lane + following distance sampled every 5 seconds
            int[] limits = {25, 25, 35, 35, 45, 45, 35, 25};
            for (int t = 5; t < durationSec; t += 5) {
                int limit = limits[(t / 40) % limits.length];

                double speed = limit + speedBias + rnd.nextGaussian() * 3;
                double over = speed - limit;
                if (over > 2) {
                    obs.add(new Observation(t, Category.SPEED_CONTROL, Math.min(1, over / 20),
                            String.format("Driving %.0f mph in a %d mph zone", speed, limit)));
                } else {
                    obs.add(new Observation(t, Category.SPEED_CONTROL, 0, "Speed within limit"));
                }

                double offset = rnd.nextGaussian() * driftTendency;
                double abs = Math.abs(offset);
                if (abs > 0.5) {
                    String side = offset > 0 ? "right" : "left";
                    obs.add(new Observation(t, Category.LANE_KEEPING, Math.min(1, (abs - 0.5) / 0.7),
                            String.format("Drifted %.1f m toward the %s lane line", abs, side)));
                } else {
                    obs.add(new Observation(t, Category.LANE_KEEPING, 0, "Centered in lane"));
                }

                double gap = 2.6 - tailgateBias + rnd.nextGaussian() * 0.4;
                if (gap < 2.0) {
                    obs.add(new Observation(t, Category.FOLLOWING_DISTANCE, Math.min(1, (2.0 - gap) / 1.5),
                            String.format("Following gap only %.1f s (recommended 2+ s)", gap)));
                } else {
                    obs.add(new Observation(t, Category.FOLLOWING_DISTANCE, 0, "Safe following distance"));
                }
            }

            // Stop signs at fixed points in the route
            int[] stopSignTimes = {38, 97, 152, 214, 271};
            for (int t : stopSignTimes) {
                boolean rolling = rnd.nextDouble() < rollingStopChance;
                if (rolling) {
                    double stopSecs = rnd.nextDouble() * 1.2;
                    obs.add(new Observation(t, Category.STOP_SIGNS, 0.4 + rnd.nextDouble() * 0.5,
                            String.format("Rolling stop - paused only %.1f s (needs a full stop)", stopSecs)));
                } else {
                    obs.add(new Observation(t, Category.STOP_SIGNS, 0, "Full stop completed"));
                }
            }

            // Turns
            int[] turnTimes = {62, 118, 175, 233, 288};
            for (int t : turnTimes) {
                if (rnd.nextDouble() < signalForgetChance) {
                    obs.add(new Observation(t, Category.TURN_SIGNALS, 0.7,
                            "Turned without signaling"));
                } else {
                    obs.add(new Observation(t, Category.TURN_SIGNALS, 0, "Signaled before turning"));
                }
            }

            obs.sort(Comparator.comparingDouble(Observation::timeSec));
            return obs;
        }
    }

    // ------------------------------------------------------------------
    // Grading
    // ------------------------------------------------------------------
    record CategoryResult(Category category, double score, int checks, int violations,
                          List<Observation> worstMoments) {
    }

    record Report(String videoName, double overall, String letter, boolean passed,
                  List<CategoryResult> results) {
    }

    static class Grader {
        static final double STRENGTH_THRESHOLD = 85;
        static final double WEAKNESS_THRESHOLD = 70;
        static final double PASS_THRESHOLD = 70;

        Report grade(String videoName, List<Observation> observations) {
            List<CategoryResult> results = new ArrayList<>();
            double overall = 0;

            for (Category c : Category.values()) {
                List<Observation> mine = observations.stream()
                        .filter(o -> o.category() == c).collect(Collectors.toList());
                double avgSeverity = mine.stream().mapToDouble(Observation::severity).average().orElse(0);
                // Amplify so a handful of real mistakes actually costs points.
                double score = Math.max(0, 100 - avgSeverity * 100 * 2.0);
                List<Observation> worst = mine.stream()
                        .filter(Observation::isViolation)
                        .sorted(Comparator.comparingDouble(Observation::severity).reversed())
                        .limit(3).collect(Collectors.toList());
                int violations = (int) mine.stream().filter(Observation::isViolation).count();
                results.add(new CategoryResult(c, score, mine.size(), violations, worst));
                overall += score * c.weight;
            }

            // A fully-missed critical category fails the test regardless of average.
            boolean criticalFail = results.stream().anyMatch(r ->
                    (r.category() == Category.STOP_SIGNS || r.category() == Category.SPEED_CONTROL)
                            && r.score() < 50);
            boolean passed = overall >= PASS_THRESHOLD && !criticalFail;
            return new Report(videoName, overall, letter(overall), passed, results);
        }

        static String letter(double s) {
            if (s >= 90) return "A";
            if (s >= 80) return "B";
            if (s >= 70) return "C";
            if (s >= 60) return "D";
            return "F";
        }
    }

    // ------------------------------------------------------------------
    // Report printing
    // ------------------------------------------------------------------
    static String time(double sec) {
        int s = (int) sec;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    static String bar(double score) {
        int filled = (int) Math.round(score / 5);
        return "[" + "#".repeat(filled) + "-".repeat(20 - filled) + "]";
    }

    static void printReport(Report r) {
        System.out.println("==============================================");
        System.out.println("  STUDENT DRIVER EVALUATION");
        System.out.println("  Video: " + r.videoName());
        System.out.println("==============================================");
        System.out.printf("OVERALL: %.0f / 100   Grade: %s   Result: %s%n%n",
                r.overall(), r.letter(), r.passed() ? "PASS" : "NEEDS MORE PRACTICE");

        System.out.println("CATEGORY SCORES");
        for (CategoryResult cr : r.results()) {
            System.out.printf("  %-26s %s %3.0f  (%d issues / %d checks)%n",
                    cr.category().label, bar(cr.score()), cr.score(), cr.violations(), cr.checks());
        }

        System.out.println("\nSTRENGTHS");
        List<CategoryResult> strengths = r.results().stream()
                .filter(c -> c.score() >= Grader.STRENGTH_THRESHOLD).collect(Collectors.toList());
        if (strengths.isEmpty()) System.out.println("  - None stood out yet. Keep practicing!");
        for (CategoryResult c : strengths)
            System.out.printf("  + %s (%.0f/100)%n", c.category().label, c.score());

        System.out.println("\nWEAKNESSES");
        List<CategoryResult> weaknesses = r.results().stream()
                .filter(c -> c.score() < Grader.WEAKNESS_THRESHOLD)
                .sorted(Comparator.comparingDouble(CategoryResult::score)).collect(Collectors.toList());
        if (weaknesses.isEmpty()) System.out.println("  - No major weaknesses found.");
        for (CategoryResult c : weaknesses)
            System.out.printf("  - %s (%.0f/100)%n", c.category().label, c.score());

        System.out.println("\nVIDEO FEEDBACK (worst moments, by timestamp)");
        r.results().stream()
                .flatMap(c -> c.worstMoments().stream())
                .sorted(Comparator.comparingDouble(Observation::timeSec))
                .forEach(o -> System.out.printf("  [%s] %-22s %s%n",
                        time(o.timeSec()), o.category().label, o.message()));

        System.out.println("\nCOACHING TIPS");
        boolean any = false;
        for (CategoryResult c : weaknesses) {
            System.out.println("  * " + tip(c.category()));
            any = true;
        }
        if (!any) System.out.println("  * Great job - keep up the consistent habits.");
        System.out.println();
    }

    static String tip(Category c) {
        return switch (c) {
            case SPEED_CONTROL -> "Check posted limits often and ease off the gas when entering lower-speed zones.";
            case LANE_KEEPING -> "Look farther ahead down the road, not at the hood; this keeps the car centered.";
            case STOP_SIGNS -> "Come to a complete stop behind the line and count \"one-one-thousand\" before moving.";
            case TURN_SIGNALS -> "Signal at least 100 feet (about 3 seconds) before every turn or lane change.";
            case FOLLOWING_DISTANCE -> "Use the 3-second rule: pick a fixed object and don't pass it before 3 seconds.";
        };
    }

    // ------------------------------------------------------------------
    // Main
    // ------------------------------------------------------------------
    public static void main(String[] args) {
        Path video = Path.of(args.length > 0 ? args[0] : "student_drive_demo.mp4");

        if (!Files.exists(video)) {
            System.out.println("(Note: '" + video + "' not found - running in demo mode with simulated data.)\n");
        }

        VideoAnalyzer analyzer = new SimulatedVideoAnalyzer(); // swap for a real CV analyzer
        List<Observation> observations = analyzer.analyze(video);

        Report report = new Grader().grade(video.getFileName().toString(), observations);
        printReport(report);
    }
}