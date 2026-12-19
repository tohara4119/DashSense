package com.example;

import nu.pattern.OpenCV;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service for detecting lane markings and monitoring lane departure.
 * <p>
 * This service uses OpenCV for image processing to identify lane markings
 * in camera frames. It applies perspective transformation, color filtering,
 * and polynomial curve fitting to detect left and right lane boundaries.
 * The service tracks lane state over time and detects when the vehicle is
 * departing from its lane.
 * </p>
 */
@Service
public class LaneDetectionService {
    private static final int PROC_WIDTH = 640;
    private static final double SRC_TOP_Y = 0.63, SRC_BOTTOM_Y = 0.95;
    private static final double SRC_TL_X = 0.45, SRC_TR_X = 0.55;
    private static final double SRC_BL_X = 0.12, SRC_BR_X = 0.88;
    private static final double DST_L = 0.25, DST_R = 0.75;
    private static final int SOBEL_THRESH = 50;
    private static final Scalar WHITE_LO = new Scalar(0, 200, 0);
    private static final Scalar WHITE_HI = new Scalar(179, 255, 255);
    private static final Scalar YELLOW_LO = new Scalar(15, 80, 100);
    private static final Scalar YELLOW_HI = new Scalar(35, 255, 255);
    private static final int N_WINDOWS = 9, MARGIN = 60, MIN_PIX = 40;
    private static final int MIN_FIT_PIXELS = 150, HIST_SMOOTH = 8;
    private static final double MIN_LANE_W = 0.25, MAX_LANE_W = 0.75, MAX_JUMP = 0.12;
    private static final double ALPHA = 0.2, LANE_WIDTH_M = 3.7;
    private static final double VEHICLE_WIDTH_M = 1.8, WARN_GAP_M = 0.30;
    private static final double CLEAR_GAP_M = 0.15;
    private static final int MAX_MISSED = 15, ENTER_FRAMES = 3, EXIT_FRAMES = 10;
    private static final int CURVE_POINTS = 30;

    private static class OpenCvRuntime {
        private static boolean loaded;

        private static synchronized void ensureLoaded() {
            if (!loaded) {
                OpenCV.loadLocally();
                loaded = true;
            }
        }
    }

    private final Lane left = new Lane();
    private final Lane right = new Lane();
    private int enterFrames;
    private int exitFrames;
    private String state = "OK";
    private String side = "";
    private double gapLeft = Double.NaN;
    private double gapRight = Double.NaN;

    /**
     * Detects lanes in a camera frame image.
     *
     * @param imageBytes the byte array containing the image data
     * @return a map containing lane detection results including left/right lane points,
     *         state (OK/WARNING/DEPARTING), side, and gap measurements
     * @throws IllegalArgumentException if the image is empty or cannot be decoded
     */
    public synchronized Map<String, Object> detect(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new IllegalArgumentException("Image frame is empty.");
        }
        OpenCvRuntime.ensureLoaded();

        MatOfByte encoded = new MatOfByte(imageBytes);
        Mat decoded = null;
        Mat frame = new Mat();
        Mat gray = new Mat();
        Mat blur = new Mat();
        Mat sobel16 = new Mat();
        Mat sobelAbs = new Mat();
        Mat gradBin = new Mat();
        Mat hls = new Mat();
        Mat white = new Mat();
        Mat yellow = new Mat();
        Mat binary = new Mat();
        Mat warped = new Mat();
        Mat hist = new Mat();
        Mat transform = new Mat();
        Mat inverseTransform = new Mat();
        try {
            decoded = Imgcodecs.imdecode(encoded, Imgcodecs.IMREAD_COLOR);
            if (decoded.empty()) {
                throw new IllegalArgumentException("Could not decode the camera frame.");
            }
            if (decoded.cols() > PROC_WIDTH) {
                double scale = PROC_WIDTH / (double) decoded.cols();
                Imgproc.resize(decoded, frame, new Size(PROC_WIDTH, Math.round(decoded.rows() * scale)));
            } else {
                decoded.copyTo(frame);
            }

            int width = frame.cols();
            int height = frame.rows();
            MatOfPoint2f source = new MatOfPoint2f(
                new Point(width * SRC_BL_X, height * SRC_BOTTOM_Y),
                new Point(width * SRC_TL_X, height * SRC_TOP_Y),
                new Point(width * SRC_TR_X, height * SRC_TOP_Y),
                new Point(width * SRC_BR_X, height * SRC_BOTTOM_Y));
            MatOfPoint2f destination = new MatOfPoint2f(
                new Point(width * DST_L, height), new Point(width * DST_L, 0),
                new Point(width * DST_R, 0), new Point(width * DST_R, height));
            transform = Imgproc.getPerspectiveTransform(source, destination);
            inverseTransform = Imgproc.getPerspectiveTransform(destination, source);
            source.release();
            destination.release();

            binary.create(frame.size(), CvType.CV_8UC1);
            binary.setTo(new Scalar(0));
            Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY);
            Imgproc.GaussianBlur(gray, blur, new Size(5, 5), 0);
            Imgproc.Sobel(blur, sobel16, CvType.CV_16S, 1, 0, 3);
            Core.convertScaleAbs(sobel16, sobelAbs);
            Imgproc.threshold(sobelAbs, gradBin, SOBEL_THRESH, 255, Imgproc.THRESH_BINARY);
            Core.bitwise_or(binary, gradBin, binary);

            Imgproc.cvtColor(frame, hls, Imgproc.COLOR_BGR2HLS);
            Core.inRange(hls, WHITE_LO, WHITE_HI, white);
            Core.inRange(hls, YELLOW_LO, YELLOW_HI, yellow);
            Core.bitwise_or(binary, white, binary);
            Core.bitwise_or(binary, yellow, binary);

            Imgproc.warpPerspective(binary, warped, transform, new Size(width, height), Imgproc.INTER_LINEAR);
            Imgproc.threshold(warped, warped, 100, 255, Imgproc.THRESH_BINARY);

            Mat bottomHalf = warped.submat(height / 2, height, 0, width);
            try {
                Core.reduce(bottomHalf, hist, 0, Core.REDUCE_SUM, CvType.CV_32S);
            } finally {
                bottomHalf.release();
            }
            int[] histogram = new int[width];
            hist.get(0, 0, histogram);
            byte[] pixels = new byte[width * height];
            warped.get(0, 0, pixels);

            int search = 2 * MARGIN;
            int leftLo = 0, leftHi = width / 2, rightLo = width / 2, rightHi = width;
            if (left.valid()) {
                int center = (int) evalX(left.coefficients, 1.0);
                if (Math.min(width, center + search) > Math.max(0, center - search)) {
                    leftLo = Math.max(0, center - search);
                    leftHi = Math.min(width, center + search);
                }
            }
            if (right.valid()) {
                int center = (int) evalX(right.coefficients, 1.0);
                if (Math.min(width, center + search) > Math.max(0, center - search)) {
                    rightLo = Math.max(0, center - search);
                    rightHi = Math.min(width, center + search);
                }
            }

            int capacity = N_WINDOWS * 2 * MARGIN * Math.max(1, height / N_WINDOWS);
            int[] leftX = new int[capacity], leftY = new int[capacity];
            int[] rightX = new int[capacity], rightY = new int[capacity];
            double[] leftFit = null, rightFit = null;
            int leftBase = peak(histogram, leftLo, leftHi);
            int rightBase = peak(histogram, rightLo, rightHi);
            if (leftBase >= 0) {
                int count = slideWindows(pixels, width, height, leftBase, leftX, leftY);
                if (count >= MIN_FIT_PIXELS) leftFit = polyfit(leftX, leftY, count, height);
            }
            if (rightBase >= 0) {
                int count = slideWindows(pixels, width, height, rightBase, rightX, rightY);
                if (count >= MIN_FIT_PIXELS) rightFit = polyfit(rightX, rightY, count, height);
            }
            if (leftFit != null && rightFit != null && !plausible(leftFit, rightFit, width)) {
                leftFit = null;
                rightFit = null;
            }
            update(left, leftFit, width);
            update(right, rightFit, width);
            updateDeparture(width);

            Point[] projectedLeft = left.valid() ? project(curve(left.coefficients, height), inverseTransform) : null;
            Point[] projectedRight = right.valid() ? project(curve(right.coefficients, height), inverseTransform) : null;
            Map<String, Object> result = new HashMap<>();
            result.put("left", normalize(projectedLeft, width, height));
            result.put("right", normalize(projectedRight, width, height));
            result.put("state", state);
            result.put("side", side);
            result.put("gapLeft", Double.isFinite(gapLeft) ? gapLeft : null);
            result.put("gapRight", Double.isFinite(gapRight) ? gapRight : null);
            return result;
        } finally {
            encoded.release();
            if (decoded != null) decoded.release();
            for (Mat mat : new Mat[]{frame, gray, blur, sobel16, sobelAbs, gradBin, hls,
                    white, yellow, binary, warped, hist, transform, inverseTransform}) {
                mat.release();
            }
        }
    }

    /**
     * Resets the lane detection state, clearing all tracked lane information.
     */
    public synchronized void reset() {
        left.reset();
        right.reset();
        state = "OK";
        side = "";
        gapLeft = Double.NaN;
        gapRight = Double.NaN;
        enterFrames = 0;
        exitFrames = 0;
    }

    /**
     * Updates the lane departure state based on current lane positions.
     *
     * @param width the width of the image in pixels
     */
    private void updateDeparture(int width) {
        if (!left.valid() || !right.valid()) {
            gapLeft = Double.NaN;
            gapRight = Double.NaN;
            return;
        }
        double leftX = evalX(left.coefficients, 1.0);
        double rightX = evalX(right.coefficients, 1.0);
        if (rightX <= leftX) return;

        double metersPerPixel = LANE_WIDTH_M / (rightX - leftX);
        double halfVehicle = VEHICLE_WIDTH_M / 2.0 / metersPerPixel;
        gapLeft = (width / 2.0 - halfVehicle - leftX) * metersPerPixel;
        gapRight = (rightX - width / 2.0 - halfVehicle) * metersPerPixel;
        side = gapLeft < gapRight ? "left" : "right";
        double minimumGap = Math.min(gapLeft, gapRight);
        String detected = minimumGap <= 0 ? "DEPARTING"
            : minimumGap <= WARN_GAP_M ? "WARNING" : "OK";
        int currentRank = rank(state), detectedRank = rank(detected);
        if (detectedRank > currentRank) {
            exitFrames = 0;
            if (++enterFrames >= ENTER_FRAMES) {
                state = detected;
                enterFrames = 0;
            }
        } else if (detectedRank < currentRank) {
            enterFrames = 0;
            double threshold = "DEPARTING".equals(state) ? 0 : WARN_GAP_M;
            if (minimumGap > threshold + CLEAR_GAP_M) {
                if (++exitFrames >= EXIT_FRAMES) {
                    state = detected;
                    exitFrames = 0;
                }
            } else {
                exitFrames = 0;
            }
        } else {
            enterFrames = 0;
            exitFrames = 0;
        }
    }

    /**
     * Returns a numeric rank for a lane departure state.
     *
     * @param value the state string (OK, WARNING, or DEPARTING)
     * @return the numeric rank (0 for OK, 1 for WARNING, 2 for DEPARTING)
     */
    private static int rank(String value) {
        return switch (value) {
            case "WARNING" -> 1;
            case "DEPARTING" -> 2;
            default -> 0;
        };
    }

    /**
     * Normalizes point coordinates to relative values (0-1 range).
     *
     * @param points the array of points to normalize
     * @param width the image width
     * @param height the image height
     * @return a list of maps containing normalized x and y coordinates
     */
    private static List<Map<String, Double>> normalize(Point[] points, int width, int height) {
        List<Map<String, Double>> result = new ArrayList<>();
        if (points == null) return result;
        for (Point point : points) {
            result.add(Map.of("x", point.x / width, "y", point.y / height));
        }
        return result;
    }

    /**
     * Finds the peak value in a histogram within a specified range.
     *
     * @param histogram the histogram array
     * @param low the lower bound index
     * @param high the upper bound index
     * @return the index of the peak value, or -1 if no peak found
     */
    private static int peak(int[] histogram, int low, int high) {
        long best = 0;
        int bestX = -1;
        for (int x = low; x < high; x++) {
            long sum = 0;
            int start = Math.max(0, x - HIST_SMOOTH);
            int end = Math.min(histogram.length - 1, x + HIST_SMOOTH);
            for (int k = start; k <= end; k++) sum += histogram[k];
            if (sum > best) {
                best = sum;
                bestX = x;
            }
        }
        return bestX;
    }

    /**
     * Uses a sliding window algorithm to collect lane pixel coordinates.
     *
     * @param pixels the pixel data array
     * @param width the image width
     * @param height the image height
     * @param startX the starting x position for the search
     * @param xs array to store x coordinates
     * @param ys array to store y coordinates
     * @return the number of pixels found
     */
    private static int slideWindows(byte[] pixels, int width, int height, int startX, int[] xs, int[] ys) {
        int windowHeight = Math.max(1, height / N_WINDOWS);
        int current = startX, count = 0;
        for (int i = 0; i < N_WINDOWS; i++) {
            int yHigh = height - i * windowHeight;
            int yLow = Math.max(0, yHigh - windowHeight);
            int xLow = Math.max(0, current - MARGIN);
            int xHigh = Math.min(width, current + MARGIN);
            int initialCount = count;
            long sumX = 0;
            for (int y = yLow; y < yHigh; y++) {
                int row = y * width;
                for (int x = xLow; x < xHigh; x++) {
                    if (pixels[row + x] != 0 && count < xs.length) {
                        xs[count] = x;
                        ys[count] = y;
                        sumX += x;
                        count++;
                    }
                }
            }
            int found = count - initialCount;
            if (found > MIN_PIX) current = (int) (sumX / found);
        }
        return count;
    }

    /**
     * Performs polynomial fitting on lane pixel coordinates.
     *
     * @param xs array of x coordinates
     * @param ys array of y coordinates
     * @param count the number of points
     * @param height the image height for normalization
     * @return the polynomial coefficients [a, b, c] for ax² + bx + c
     */
    private static double[] polyfit(int[] xs, int[] ys, int count, int height) {
        double s0 = count, s1 = 0, s2 = 0, s3 = 0, s4 = 0, t0 = 0, t1 = 0, t2 = 0;
        for (int i = 0; i < count; i++) {
            double t = ys[i] / (double) height, x = xs[i], tSquared = t * t;
            s1 += t;
            s2 += tSquared;
            s3 += tSquared * t;
            s4 += tSquared * tSquared;
            t0 += x;
            t1 += x * t;
            t2 += x * tSquared;
        }
        return solve3(new double[][]{{s4, s3, s2}, {s3, s2, s1}, {s2, s1, s0}},
            new double[]{t2, t1, t0});
    }

    /**
     * Solves a 3x3 linear system using Gaussian elimination.
     *
     * @param matrix the 3x3 coefficient matrix
     * @param vector the right-hand side vector
     * @return the solution vector, or null if the matrix is singular
     */
    private static double[] solve3(double[][] matrix, double[] vector) {
        for (int col = 0; col < 3; col++) {
            int pivot = col;
            for (int row = col + 1; row < 3; row++) {
                if (Math.abs(matrix[row][col]) > Math.abs(matrix[pivot][col])) pivot = row;
            }
            if (Math.abs(matrix[pivot][col]) < 1e-9) return null;
            double[] row = matrix[col];
            matrix[col] = matrix[pivot];
            matrix[pivot] = row;
            double value = vector[col];
            vector[col] = vector[pivot];
            vector[pivot] = value;
            for (int rowIndex = col + 1; rowIndex < 3; rowIndex++) {
                double factor = matrix[rowIndex][col] / matrix[col][col];
                for (int column = col; column < 3; column++) {
                    matrix[rowIndex][column] -= factor * matrix[col][column];
                }
                vector[rowIndex] -= factor * vector[col];
            }
        }
        double[] solution = new double[3];
        for (int row = 2; row >= 0; row--) {
            double value = vector[row];
            for (int col = row + 1; col < 3; col++) value -= matrix[row][col] * solution[col];
            solution[row] = value / matrix[row][row];
        }
        return solution;
    }

    /**
     * Evaluates the polynomial at a given t value.
     *
     * @param coefficients the polynomial coefficients [a, b, c]
     * @param t the normalized y position (0 at top, 1 at bottom)
     * @return the x coordinate at the given t
     */
    private static double evalX(double[] coefficients, double t) {
        return coefficients[0] * t * t + coefficients[1] * t + coefficients[2];
    }

    /**
     * Checks if two lane fits are geometrically plausible.
     *
     * @param left the left lane polynomial coefficients
     * @param right the right lane polynomial coefficients
     * @param width the image width
     * @return true if the lanes are plausible, false otherwise
     */
    private static boolean plausible(double[] left, double[] right, int width) {
        double bottomWidth = evalX(right, 1) - evalX(left, 1);
        double topWidth = evalX(right, 0) - evalX(left, 0);
        if (bottomWidth < MIN_LANE_W * width || bottomWidth > MAX_LANE_W * width) return false;
        if (topWidth < MIN_LANE_W * width || topWidth > MAX_LANE_W * width) return false;
        double ratio = topWidth / bottomWidth;
        return ratio > 0.6 && ratio < 1.6;
    }

    /**
     * Updates a lane with new fit data using exponential smoothing.
     *
     * @param lane the lane object to update
     * @param fit the new polynomial fit
     * @param width the image width
     */
    private static void update(Lane lane, double[] fit, int width) {
        if (fit != null && lane.valid()
                && Math.abs(evalX(fit, 1) - evalX(lane.coefficients, 1)) > MAX_JUMP * width) {
            fit = null;
        }
        if (fit != null) {
            if (!lane.valid()) {
                lane.coefficients = fit.clone();
            } else {
                for (int i = 0; i < 3; i++) {
                    lane.coefficients[i] = ALPHA * fit[i] + (1 - ALPHA) * lane.coefficients[i];
                }
            }
            lane.missed = 0;
        } else if (lane.valid() && ++lane.missed > MAX_MISSED) {
            lane.reset();
        }
    }

    /**
     * Generates points along a polynomial curve.
     *
     * @param coefficients the polynomial coefficients
     * @param height the image height
     * @return an array of points along the curve
     */
    private static Point[] curve(double[] coefficients, int height) {
        Point[] points = new Point[CURVE_POINTS];
        for (int i = 0; i < CURVE_POINTS; i++) {
            double t = i / (double) (CURVE_POINTS - 1);
            points[i] = new Point(evalX(coefficients, t), t * height);
        }
        return points;
    }

    /**
     * Projects points from bird's-eye view back to original perspective.
     *
     * @param points the points in bird's-eye view
     * @param inverseTransform the inverse perspective transformation matrix
     * @return the projected points in original perspective
     */
    private static Point[] project(Point[] points, Mat inverseTransform) {
        MatOfPoint2f input = new MatOfPoint2f(points);
        MatOfPoint2f output = new MatOfPoint2f();
        try {
            Core.perspectiveTransform(input, output, inverseTransform);
            return output.toArray();
        } finally {
            input.release();
            output.release();
        }
    }

    /**
     * Inner class representing a detected lane.
     */
    private static final class Lane {
        private double[] coefficients;
        private int missed;

        /**
         * Checks if this lane has valid coefficients.
         *
         * @return true if the lane is valid, false otherwise
         */
        private boolean valid() {
            return coefficients != null;
        }

        /**
         * Resets the lane to an invalid state.
         */
        private void reset() {
            coefficients = null;
            missed = 0;
        }
    }
}
