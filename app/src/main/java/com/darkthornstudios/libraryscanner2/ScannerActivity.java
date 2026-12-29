package com.darkthornstudios.libraryscanner2;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.Rect;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import android.media.Image;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Set;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutionException;

public class ScannerActivity extends AppCompatActivity {

    private PreviewView cameraPreview;
    private TextView txtScannerStatus;
    private TextView txtScanInstructions;
    private Button btnStartScan;
    private Button btnStopScan;
    private ImageButton btnFlash;
    private ImageButton btnBack;
    private ProcessCameraProvider cameraProvider;
    private Camera camera;
    private TextView txtRecognisedText;
    private ImageAnalysis imageAnalysis;
    private TextRecognizer textRecognizer;
    private ExecutorService cameraExecutor;
    private View ocrResultsPanel;


    private final List<DetectedTextRegion> latestTextRegions =
            new ArrayList<>();
    private final List<DetectedTextLine> latestTextLines =
            new ArrayList<>();
    private final List<BookCandidate> bookCandidates =
            new ArrayList<>();

    // Books currently being tracked
    private final List<TrackedBook> trackedBooks = new ArrayList<>();

    // Frame counter
    private int currentFrameNumber = 0;

    // Unique book ID generator
    private int nextBookId = 1;

    // Maximum frames a book can disappear before removal
    private static final int MAX_MISSED_FRAMES = 5;

    private volatile long lastAnalysisTime = 0;
    private static final long ANALYSIS_INTERVAL = 500;
    private boolean flashEnabled = false;
    private CameraSelector cameraSelector;
    private final Map<String, String> detectedTexts = new LinkedHashMap<>();
    private final ScanSessionController scanSessions = new ScanSessionController();
    private final AtomicBoolean recognizerClosed = new AtomicBoolean(false);
    private static final int MAX_RETAINED_UNIQUE_TEXTS = 500;


    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    isGranted -> {

                        if (isGranted) {
                            startCamera();
                        } else {
                            showCameraPermissionDenied();
                        }

                    });


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_scanner);

        initialiseViews();

        initialiseOCR();

        setupButtons();

        cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

        checkCameraPermission();
    }

    private void initialiseViews() {

        cameraPreview = findViewById(R.id.cameraPreview);

        txtScannerStatus = findViewById(R.id.txtScannerStatus);
        txtScanInstructions = findViewById(R.id.txtScanInstructions);

        btnStartScan = findViewById(R.id.btnStartScan);
        btnStopScan = findViewById(R.id.btnStopScan);

        btnFlash = findViewById(R.id.btnFlash);
        btnBack = findViewById(R.id.btnBack);

        txtRecognisedText = findViewById(R.id.txtRecognisedText);

        ocrResultsPanel = findViewById(R.id.ocrResultsPanel);

    }

    private void setupButtons() {

        btnBack.setOnClickListener(v -> finish());

        btnStartScan.setOnClickListener(v -> startScanning());

        btnStopScan.setOnClickListener(v -> stopScanning());

        btnFlash.setOnClickListener(v -> toggleFlash());

    }

    private void checkCameraPermission() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {

            startCamera();

        } else {

            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);

        }

    }

    private void startCamera() {

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {

            try {

                if (scanSessions.isDestroyed()) {
                    return;
                }

                cameraProvider = cameraProviderFuture.get();

                bindCamera();

            } catch (ExecutionException | InterruptedException e) {

                txtScannerStatus.setText("Unable to start camera");

                Toast.makeText(
                        this,
                        "Camera initialization failed",
                        Toast.LENGTH_LONG
                ).show();

                e.printStackTrace();

            }

        }, ContextCompat.getMainExecutor(this));

    }

    private void bindCamera() {

        if (cameraProvider == null) {
            return;
        }

        cameraProvider.unbindAll();

        // Camera Preview
        Preview preview = new Preview.Builder()
                .build();

        preview.setSurfaceProvider(
                cameraPreview.getSurfaceProvider()
        );

        // Image Analysis
        imageAnalysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(
                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .build();

        // Bind Camera
        try {

            camera = cameraProvider.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    imageAnalysis
            );

            txtScannerStatus.setText("Camera ready");

        } catch (Exception e) {

            txtScannerStatus.setText("Camera unavailable");

            Toast.makeText(
                    this,
                    "Unable to bind camera",
                    Toast.LENGTH_LONG
            ).show();

            e.printStackTrace();

        }

    }

    private void startScanning() {

        if (scanSessions.isDestroyed()) {
            return;
        }
        scanSessions.startSession();

        lastAnalysisTime = 0;

        btnStartScan.setVisibility(Button.GONE);
        btnStopScan.setVisibility(Button.VISIBLE);

        txtScannerStatus.setText("Scanning bookshelf...");

        txtScanInstructions.setText(
                "Move slowly across the bookshelf"
        );

        txtRecognisedText.setText(
                "Waiting for text..."
        );

        txtRecognisedText.setVisibility(TextView.VISIBLE);

        trackedBooks.clear();

        bookCandidates.clear();

        latestTextLines.clear();
        latestTextRegions.clear();
        synchronized (detectedTexts) {
            detectedTexts.clear();
        }

        currentFrameNumber = 0;

        nextBookId = 1;

        ocrResultsPanel.setVisibility(View.VISIBLE);
        startImageAnalysis();

    }

    private void stopScanning() {

        scanSessions.stopSession();

        if (imageAnalysis != null) {
            imageAnalysis.clearAnalyzer();
        }

        btnStartScan.setVisibility(Button.VISIBLE);
        btnStopScan.setVisibility(Button.GONE);

        txtScannerStatus.setText("Camera ready");

        txtScanInstructions.setText(
                "Point your camera at a bookshelf"
        );

        txtRecognisedText.setText(
                "Scanning stopped"
        );

        ocrResultsPanel.setVisibility(View.GONE);

    }

    private void startImageAnalysis() {

        if (imageAnalysis == null || cameraExecutor == null) {
            return;
        }

        imageAnalysis.setAnalyzer(
                cameraExecutor,
                imageProxy -> processImage(imageProxy)
        );

    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void processImage(ImageProxy imageProxy) {

        long operationSession = scanSessions.tryStartOperation();
        if (operationSession < 0) {
            imageProxy.close();
            return;
        }

        AtomicBoolean imageClosed = new AtomicBoolean(false);
        boolean completionListenerAttached = false;
        try {
            long currentTime = System.currentTimeMillis();
            if (currentTime - lastAnalysisTime < ANALYSIS_INTERVAL) {
                closeImageAndFinish(imageProxy, imageClosed, operationSession);
                return;
            }
            lastAnalysisTime = currentTime;

            Image mediaImage = imageProxy.getImage();
            if (mediaImage == null) {
                closeImageAndFinish(imageProxy, imageClosed, operationSession);
                return;
            }

            InputImage inputImage = InputImage.fromMediaImage(
                    mediaImage,
                    imageProxy.getImageInfo().getRotationDegrees()
            );
            com.google.android.gms.tasks.Task<Text> recognitionTask =
                    textRecognizer.process(inputImage);

            recognitionTask.addOnCompleteListener(
                    Runnable::run,
                    task -> closeImageAndFinish(imageProxy, imageClosed, operationSession)
            );
            completionListenerAttached = true;
            recognitionTask.addOnSuccessListener(
                    ContextCompat.getMainExecutor(this),
                    results -> {
                        if (scanSessions.isCurrentSession(operationSession)) {
                            displayRecognisedText(results);
                        }
                    }
            );
            recognitionTask.addOnFailureListener(
                    ContextCompat.getMainExecutor(this),
                    exception -> {
                        if (scanSessions.isCurrentSession(operationSession)) {
                            txtScannerStatus.setText("Text recognition error");
                        }
                        Log.e("ShelfWiseOCR", "Text recognition failed", exception);
                    }
            );
        } catch (RuntimeException exception) {
            if (!completionListenerAttached) {
                closeImageAndFinish(imageProxy, imageClosed, operationSession);
            }
            Log.e("ShelfWiseOCR", "Unable to submit image for text recognition", exception);
        }

    }

    private void closeImageAndFinish(
            ImageProxy imageProxy,
            AtomicBoolean imageClosed,
            long operationSession) {

        if (!imageClosed.compareAndSet(false, true)) {
            return;
        }

        try {
            imageProxy.close();
        } finally {
            scanSessions.finishOperation(operationSession);
            if (scanSessions.isDestroyed()) {
                closeTextRecognizer();
            }
        }
    }

    private void displayRecognisedText(Text results) {

        collectDetectedText(results);

        extractTextLines(results);

        groupDetectedLines();

        updateBookTracking();

        String displayOutput = buildTrackedBookReport();

        txtRecognisedText.setText(displayOutput);
        txtScannerStatus.setText("Tracked books: " + trackedBooks.size());
    }

    private String normaliseText(String text)
    {
        if (text == null)
        {
            return "";
        }
         return text.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void collectDetectedText(Text results) {

        for (Text.TextBlock block : results.getTextBlocks()) {

            String originalText = block.getText().trim();

            if (originalText.isEmpty()) {
                continue;
            }

            String normalisedText = normaliseText(originalText);

            synchronized (detectedTexts) {

                if (!detectedTexts.containsKey(normalisedText)) {

                    detectedTexts.put(normalisedText, originalText);

                    if (detectedTexts.size() > MAX_RETAINED_UNIQUE_TEXTS) {
                        Iterator<String> oldest = detectedTexts.keySet().iterator();
                        if (oldest.hasNext()) {
                            oldest.next();
                            oldest.remove();
                        }
                    }

                    Log.d("ShelfWiseOCR",
                            "New text detected: " + originalText);
                }
            }
        }
    }

    private void toggleFlash() {

        if (camera == null) {
            return;
        }

        if (!camera.getCameraInfo().hasFlashUnit()) {

            Toast.makeText(
                    this,
                    "This camera does not have a flashlight",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        flashEnabled = !flashEnabled;

        camera.getCameraControl().enableTorch(flashEnabled);

        if (flashEnabled) {

            txtScannerStatus.setText("Flash enabled");

        } else {

            txtScannerStatus.setText(
                    scanSessions.isScanning() ? "Scanning bookshelf..." : "Camera ready"
            );

        }

    }

    private void showCameraPermissionDenied() {

        txtScannerStatus.setText("Camera permission required");

        Toast.makeText(
                this,
                "Camera permission is required to scan books",
                Toast.LENGTH_LONG
        ).show();

    }

    private void initialiseOCR() {

        textRecognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        cameraExecutor = Executors.newSingleThreadExecutor();

    }

    @Override
    protected void onDestroy() {

        scanSessions.destroy();

        if (imageAnalysis != null) {
            imageAnalysis.clearAnalyzer();
        }

        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        if (camera != null) {
            camera.getCameraControl().enableTorch(false);
            camera = null;
        }

        if (!scanSessions.isOperationInFlight()) {
            closeTextRecognizer();
        }

        super.onDestroy();

    }

    private void closeTextRecognizer() {
        if (textRecognizer != null && recognizerClosed.compareAndSet(false, true)) {
            textRecognizer.close();
            textRecognizer = null;
        }
    }

    private void extractTextLines(Text results) {

        latestTextLines.clear();

        for (Text.TextBlock block : results.getTextBlocks()) {

            for (Text.Line line : block.getLines()) {

                String lineText = line.getText().trim();

                Rect boundingBox = line.getBoundingBox();

                if (lineText.isEmpty() || boundingBox == null) {
                    continue;
                }

                String orientation =
                        detectTextOrientation(boundingBox);

                DetectedTextLine detectedLine =
                        new DetectedTextLine(
                                lineText,
                                boundingBox,
                                orientation,
                                -1.0f
                        );

                latestTextLines.add(detectedLine);
            }
        }
    }

    private String detectTextOrientation(Rect box) {

        if (box == null) {
            return "UNKNOWN";
        }

        int width = box.width();
        int height = box.height();

        if (width <= 0 || height <= 0) {
            return "UNKNOWN";
        }

        float aspectRatio = (float) width / height;

        if (aspectRatio >= 1.25f) {
            return "HORIZONTAL";
        }

        if (aspectRatio <= 0.80f) {
            return "VERTICAL";
        }

        return "SQUARE";
    }

    private boolean shouldGroupLines(
            DetectedTextLine first,
            DetectedTextLine second) {

        if (!first.getOrientation().equals(second.getOrientation())) {
            return false;
        }

        Rect a = first.getBoundingBox();
        Rect b = second.getBoundingBox();

        if ("VERTICAL".equals(first.getOrientation())) {

            int overlap = Math.max(
                    0,
                    Math.min(a.right, b.right)
                            - Math.max(a.left, b.left)
            );

            int smallerWidth = Math.min(a.width(), b.width());

            if (smallerWidth <= 0) {
                return false;
            }

            float overlapRatio = (float) overlap / smallerWidth;

            float centerDistance = Math.abs(
                    a.centerX() - b.centerX()
            );

            return overlapRatio >= 0.30f
                    || centerDistance <= Math.max(20, smallerWidth * 0.5f);
        }

        if ("HORIZONTAL".equals(first.getOrientation())) {

            int overlap = Math.max(
                    0,
                    Math.min(a.bottom, b.bottom)
                            - Math.max(a.top, b.top)
            );

            int smallerHeight = Math.min(a.height(), b.height());

            if (smallerHeight <= 0) {
                return false;
            }

            float overlapRatio = (float) overlap / smallerHeight;

            int horizontalGap = Math.max(
                    0,
                    Math.max(a.left, b.left)
                            - Math.min(a.right, b.right)
            );

            return overlapRatio >= 0.30f
                    && horizontalGap <= Math.max(40, smallerHeight * 2);
        }

        return false;
    }

    private void groupDetectedLines() {

        bookCandidates.clear();

        for (DetectedTextLine line : latestTextLines) {

            boolean grouped = false;

            for (BookCandidate candidate : bookCandidates) {

                boolean matches = false;

                for (DetectedTextLine existingLine : candidate.getLines()) {

                    if (shouldGroupLines(existingLine, line)) {
                        matches = true;
                        break;
                    }
                }

                if (matches) {

                    candidate.addLine(line);
                    grouped = true;
                    break;
                }
            }

            if (!grouped) {

                bookCandidates.add(
                        new BookCandidate(line)
                );
            }
        }
    }

    private String buildCandidateReport() {

        StringBuilder report = new StringBuilder();

        report.append("BOOK CANDIDATES: ")
                .append(bookCandidates.size())
                .append("\n\n");

        int candidateNumber = 1;

        for (BookCandidate candidate : bookCandidates) {

            Rect box = candidate.getBoundingBox();

            report.append("BOOK CANDIDATE ")
                    .append(candidateNumber++)
                    .append("\n");

            report.append("Orientation: ")
                    .append(candidate.getOrientation())
                    .append("\n");

            report.append("Position: ")
                    .append(box.left)
                    .append(", ")
                    .append(box.top)
                    .append("\n");

            report.append("Dimensions: ")
                    .append(box.width())
                    .append(" x ")
                    .append(box.height())
                    .append("\n");

            report.append("Detected text:\n");

            for (DetectedTextLine line : candidate.getLines()) {

                report.append("  • ")
                        .append(line.getText())
                        .append("\n");
            }

            report.append("\n----------------------\n\n");
        }

        return report.toString();
    }

    private float calculateIoU(Rect first, Rect second) {

        int left = Math.max(first.left, second.left);
        int top = Math.max(first.top, second.top);

        int right = Math.min(first.right, second.right);
        int bottom = Math.min(first.bottom, second.bottom);

        int intersectionWidth = Math.max(0, right - left);
        int intersectionHeight = Math.max(0, bottom - top);

        int intersectionArea =
                intersectionWidth * intersectionHeight;

        int firstArea = first.width() * first.height();
        int secondArea = second.width() * second.height();

        int unionArea =
                firstArea + secondArea - intersectionArea;

        if (unionArea <= 0) {
            return 0f;
        }

        return (float) intersectionArea / unionArea;
    }

    private float calculateCentreDistance(Rect first, Rect second) {

        float dx = first.centerX() - second.centerX();
        float dy = first.centerY() - second.centerY();

        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private void updateBookTracking() {

        currentFrameNumber++;

        Set<Integer> matchedBookIds = new HashSet<>();

        for (BookCandidate candidate : bookCandidates) {

            TrackedBook bestMatch = null;

            float bestScore = -Float.MAX_VALUE;

            Rect candidateBox = candidate.getBoundingBox();

            for (TrackedBook trackedBook : trackedBooks) {

                if (matchedBookIds.contains(trackedBook.getId())) {
                    continue;
                }

                if (trackedBook.getMissedFrames() > MAX_MISSED_FRAMES) {
                    continue;
                }

                if (!trackedBook.getOrientation()
                        .equals(candidate.getOrientation())) {
                    continue;
                }

                Rect trackedBox = trackedBook.getBoundingBox();

                float iou = calculateIoU(
                        candidateBox,
                        trackedBox
                );

                float distance = calculateCentreDistance(
                        candidateBox,
                        trackedBox
                );

                float maxDimension = Math.max(
                        Math.max(candidateBox.width(), candidateBox.height()),
                        Math.max(trackedBox.width(), trackedBox.height())
                );

                float allowedDistance = Math.max(
                        40f,
                        maxDimension * 0.75f
                );

                boolean isMatch = iou >= 0.10f
                        || distance <= allowedDistance;

                if (!isMatch) {
                    continue;
                }

                float score = iou
                        - (distance / allowedDistance) * 0.25f;

                if (score > bestScore) {

                    bestScore = score;

                    bestMatch = trackedBook;
                }
            }

            if (bestMatch != null) {

                // Update an existing book
                bestMatch.update(candidate, currentFrameNumber);

                matchedBookIds.add(bestMatch.getId());

                Log.d("ShelfWiseTracking",
                        "Updated Book ID: " + bestMatch.getId());

            } else {

                // Create a new tracked book
                TrackedBook newBook = new TrackedBook(
                        nextBookId++,
                        candidate,
                        currentFrameNumber
                );

                trackedBooks.add(newBook);

                matchedBookIds.add(newBook.getId());

                Log.d("ShelfWiseTracking",
                        "New Book ID: " + newBook.getId());
            }
        }

        // Mark books not detected in this frame
        for (TrackedBook trackedBook : trackedBooks) {

            if (!matchedBookIds.contains(trackedBook.getId())) {

                trackedBook.markMissing();
            }
        }

        // Remove books that have disappeared for too long
        trackedBooks.removeIf(
                book -> book.getMissedFrames() > MAX_MISSED_FRAMES
        );
    }

    private String buildTrackedBookReport() {

        StringBuilder report = new StringBuilder();

        report.append("TRACKED BOOKS: ")
                .append(trackedBooks.size())
                .append("\n");

        report.append("FRAME: ")
                .append(currentFrameNumber)
                .append("\n\n");

        for (TrackedBook book : trackedBooks) {

            Rect box = book.getBoundingBox();

            report.append("BOOK ID: ")
                    .append(book.getId())
                    .append("\n");

            report.append("Orientation: ")
                    .append(book.getOrientation())
                    .append("\n");

            report.append("Position: ")
                    .append(box.left)
                    .append(", ")
                    .append(box.top)
                    .append("\n");

            report.append("Missed frames: ")
                    .append(book.getMissedFrames())
                    .append("\n");

            report.append("Detected text:\n");

            for (DetectedTextLine line : book.getLines()) {

                report.append("  • ")
                        .append(line.getText())
                        .append("\n");
            }

            report.append("\n----------------------\n\n");
        }

        return report.toString();
    }





    private static class DetectedTextRegion {


        private final String text;
        private final Rect boundingBox;
        private final String orientation;

        public DetectedTextRegion(
                String text,
                Rect boundingBox,
                String orientation) {

            this.text = text;
            this.boundingBox = new Rect(boundingBox);
            this.orientation = orientation;
        }

        public String getText() {
            return text;
        }

        public Rect getBoundingBox() {
            return new Rect(boundingBox);
        }

        public String getOrientation() {
            return orientation;
        }
    }

    private static class DetectedTextLine {

        private final String text;
        private final Rect boundingBox;
        private final String orientation;
        private final float confidence;

        public DetectedTextLine(
                String text,
                Rect boundingBox,
                String orientation,
                float confidence) {

            this.text = text;
            this.boundingBox = new Rect(boundingBox);
            this.orientation = orientation;
            this.confidence = confidence;
        }

        public String getText() {
            return text;
        }

        public Rect getBoundingBox() {
            return new Rect(boundingBox);
        }

        public String getOrientation() {
            return orientation;
        }

        public float getConfidence() {
            return confidence;
        }
    }

    private static class BookCandidate {

        private final List<DetectedTextLine> lines = new ArrayList<>();

        private final Rect boundingBox = new Rect();

        private String orientation;

        public BookCandidate(DetectedTextLine firstLine) {

            orientation = firstLine.getOrientation();

            addLine(firstLine);
        }

        public void addLine(DetectedTextLine line) {

            Rect lineBox = line.getBoundingBox();

            lines.add(line);

            if (lines.size() == 1) {
                boundingBox.set(lineBox);
            } else {
                boundingBox.union(lineBox);
            }
        }

        public List<DetectedTextLine> getLines() {
            return lines;
        }

        public Rect getBoundingBox() {
            return new Rect(boundingBox);
        }

        public String getOrientation() {
            return orientation;
        }
    }

    private static class TrackedBook {

        private final int id;

        private final List<DetectedTextLine> lines = new ArrayList<>();

        private final Rect boundingBox = new Rect();

        private String orientation;

        private int lastSeenFrame;

        private int missedFrames = 0;

        public TrackedBook(int id, BookCandidate candidate, int frameNumber) {

            this.id = id;

            update(candidate, frameNumber);
        }

        public void update(BookCandidate candidate, int frameNumber) {

            lines.clear();

            lines.addAll(candidate.getLines());

            boundingBox.set(candidate.getBoundingBox());

            orientation = candidate.getOrientation();

            lastSeenFrame = frameNumber;

            missedFrames = 0;
        }

        public int getId() {
            return id;
        }

        public List<DetectedTextLine> getLines() {
            return lines;
        }

        public Rect getBoundingBox() {
            return new Rect(boundingBox);
        }

        public String getOrientation() {
            return orientation;
        }

        public int getMissedFrames() {
            return missedFrames;
        }

        public void markMissing() {
            missedFrames++;
        }
    }
}

