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

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ViewPort;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.view.transform.CoordinateTransform;
import androidx.camera.view.transform.ImageProxyTransformFactory;
import androidx.camera.view.transform.OutputTransform;
import androidx.core.content.ContextCompat;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import android.media.Image;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;
import com.darkthornstudios.libraryscanner2.detection.TextGroupingEngine;
import com.darkthornstudios.libraryscanner2.tracking.BookTrackingEngine;
import com.darkthornstudios.libraryscanner2.tracking.TrackedBook;
import com.darkthornstudios.libraryscanner2.overlay.BookDetectionOverlay;
import com.darkthornstudios.libraryscanner2.overlay.DetectionOverlayItem;
import com.darkthornstudios.libraryscanner2.observation.BookTextSnapshot;
import com.darkthornstudios.libraryscanner2.observation.TextObservationStabilizer;
import com.darkthornstudios.libraryscanner2.recognition.BookRecognitionResult;
import com.darkthornstudios.libraryscanner2.recognition.BookTextRecognitionEngine;

import android.graphics.RectF;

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
    private BookDetectionOverlay bookDetectionOverlay;
    private boolean waitingForPreviewLayout;
    private final ImageProxyTransformFactory imageProxyTransformFactory =
            new ImageProxyTransformFactory();

    private final View.OnLayoutChangeListener previewLayoutListener =
            new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(
                        View view,
                        int left,
                        int top,
                        int right,
                        int bottom,
                        int oldLeft,
                        int oldTop,
                        int oldRight,
                        int oldBottom) {
                if (cameraPreview != null && cameraPreview.getViewPort() != null) {
                    cameraPreview.removeOnLayoutChangeListener(this);
                    waitingForPreviewLayout = false;
                    bindCamera();
                }
                }
            };


    private final TextGroupingEngine textGroupingEngine = new TextGroupingEngine();
    private final BookTrackingEngine bookTrackingEngine = new BookTrackingEngine();
    private final TextObservationStabilizer textObservationStabilizer =
            new TextObservationStabilizer();
    private final BookTextRecognitionEngine bookTextRecognitionEngine =
            new BookTextRecognitionEngine();
    private List<BookTextSnapshot> latestBookTextSnapshots = Collections.emptyList();
    private List<BookRecognitionResult> latestBookRecognitionResults = Collections.emptyList();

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
        cameraPreview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        imageProxyTransformFactory.setUsingRotationDegrees(true);
        // ML Kit receives the full ImageProxy buffer plus rotationDegrees, not a crop-relative image.
        imageProxyTransformFactory.setUsingCropRect(false);
        bookDetectionOverlay = findViewById(R.id.bookDetectionOverlay);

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

        if (cameraProvider == null || scanSessions.isDestroyed()) {
            return;
        }

        ViewPort viewPort = cameraPreview.getViewPort();
        if (viewPort == null) {
            if (!waitingForPreviewLayout) {
                waitingForPreviewLayout = true;
                cameraPreview.addOnLayoutChangeListener(previewLayoutListener);
            }
            return;
        }
        waitingForPreviewLayout = false;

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

        UseCaseGroup useCaseGroup = new UseCaseGroup.Builder()
                .setViewPort(viewPort)
                .addUseCase(preview)
                .addUseCase(imageAnalysis)
                .build();

        // Bind both use cases to the PreviewView viewport so their visible crop matches.
        try {

            camera = cameraProvider.bindToLifecycle(
                    this,
                    cameraSelector,
                    useCaseGroup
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

        bookTrackingEngine.reset();
        textObservationStabilizer.reset();
        latestBookTextSnapshots = Collections.emptyList();
        latestBookRecognitionResults = Collections.emptyList();
        bookDetectionOverlay.clear();
        synchronized (detectedTexts) {
            detectedTexts.clear();
        }

        ocrResultsPanel.setVisibility(View.VISIBLE);
        startImageAnalysis();

    }

    private void stopScanning() {

        scanSessions.stopSession();
        textObservationStabilizer.reset();
        latestBookTextSnapshots = Collections.emptyList();
        latestBookRecognitionResults = Collections.emptyList();
        bookDetectionOverlay.clear();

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
            // Capture from this exact proxy before ML Kit completes and closes it.
            OutputTransform sourceTransform =
                    imageProxyTransformFactory.getOutputTransform(imageProxy);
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
                            displayRecognisedText(results, sourceTransform);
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

    private void displayRecognisedText(Text results, OutputTransform sourceTransform) {

        collectDetectedText(results);

        List<DetectedTextLine> lines = extractTextLines(results);
        List<BookCandidate> candidates = textGroupingEngine.groupLines(lines);
        Set<Integer> previouslyTrackedIds = new HashSet<>();
        for (TrackedBook book : bookTrackingEngine.getTrackedBooks()) {
            previouslyTrackedIds.add(book.getId());
        }
        List<TrackedBook> trackedBooks = bookTrackingEngine.update(candidates);
        latestBookTextSnapshots = textObservationStabilizer.processFrame(
                bookTrackingEngine.getCurrentFrameNumber(), trackedBooks);
        List<BookRecognitionResult> recognitionResults = new ArrayList<>(latestBookTextSnapshots.size());
        for (BookTextSnapshot snapshot : latestBookTextSnapshots) {
            recognitionResults.add(bookTextRecognitionEngine.recognize(snapshot));
        }
        latestBookRecognitionResults = Collections.unmodifiableList(recognitionResults);
        updateDetectionOverlay(trackedBooks, previouslyTrackedIds, sourceTransform);

        String displayOutput = buildTrackedBookReport(trackedBooks);

        txtRecognisedText.setText(displayOutput);
        txtScannerStatus.setText("Tracked books: " + trackedBooks.size());
    }

    private void updateDetectionOverlay(
            List<TrackedBook> trackedBooks,
            Set<Integer> previouslyTrackedIds,
            OutputTransform sourceTransform) {

        OutputTransform targetTransform = cameraPreview.getOutputTransform();
        if (targetTransform == null) {
            bookDetectionOverlay.clear();
            return;
        }

        CoordinateTransform coordinateTransform =
                new CoordinateTransform(sourceTransform, targetTransform);
        int currentFrame = bookTrackingEngine.getCurrentFrameNumber();
        List<DetectionOverlayItem> overlayItems = new ArrayList<>();

        for (TrackedBook book : trackedBooks) {
            if (book.getLastSeenFrame() != currentFrame) {
                continue;
            }

            TextBounds bounds = book.getBounds();
            RectF previewBounds = new RectF(
                    bounds.getLeft(), bounds.getTop(),
                    bounds.getRight(), bounds.getBottom());
            coordinateTransform.mapRect(previewBounds);

            StringBuilder recognisedText = new StringBuilder();
            for (DetectedTextLine line : book.getLines()) {
                if (recognisedText.length() > 0) {
                    recognisedText.append(" ");
                }
                recognisedText.append(line.getText());
            }

            DetectionOverlayItem.DetectionState state =
                    previouslyTrackedIds.contains(book.getId())
                            ? DetectionOverlayItem.DetectionState.ESTABLISHED_TRACK
                            : DetectionOverlayItem.DetectionState.NEW_CANDIDATE;
            overlayItems.add(new DetectionOverlayItem(
                    book.getId(),
                    previewBounds.left,
                    previewBounds.top,
                    previewBounds.right,
                    previewBounds.bottom,
                    state,
                    recognisedText.toString()));
        }
        bookDetectionOverlay.setItems(overlayItems);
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
        textObservationStabilizer.reset();
        latestBookTextSnapshots = Collections.emptyList();
        latestBookRecognitionResults = Collections.emptyList();

        if (cameraPreview != null && waitingForPreviewLayout) {
            cameraPreview.removeOnLayoutChangeListener(previewLayoutListener);
            waitingForPreviewLayout = false;
        }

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

    private List<DetectedTextLine> extractTextLines(Text results) {

        List<DetectedTextLine> lines = new ArrayList<>();

        for (Text.TextBlock block : results.getTextBlocks()) {

            for (Text.Line line : block.getLines()) {

                String lineText = line.getText().trim();

                android.graphics.Rect boundingBox = line.getBoundingBox();

                if (lineText.isEmpty() || boundingBox == null) {
                    continue;
                }

                TextBounds bounds = new TextBounds(
                        boundingBox.left,
                        boundingBox.top,
                        boundingBox.right,
                        boundingBox.bottom);
                String orientation = textGroupingEngine.detectOrientation(bounds);

                lines.add(new DetectedTextLine(lineText, bounds, orientation, -1.0f));
            }
        }
        return lines;
    }

    private String buildTrackedBookReport(List<TrackedBook> trackedBooks) {
        StringBuilder report = new StringBuilder();
        report.append("TRACKED BOOKS: ").append(trackedBooks.size()).append("\n");
        report.append("FRAME: ").append(bookTrackingEngine.getCurrentFrameNumber()).append("\n\n");

        for (TrackedBook book : trackedBooks) {
            TextBounds box = book.getBounds();
            report.append("BOOK ID: ").append(book.getId()).append("\n");
            report.append("Orientation: ").append(book.getOrientation()).append("\n");
            report.append("Position: ").append(box.getLeft()).append(", ").append(box.getTop()).append("\n");
            report.append("Missed frames: ").append(book.getMissedFrames()).append("\n");
            report.append("Detected text:\n");
            for (DetectedTextLine line : book.getLines()) {
                report.append("  \u00e2\u20ac\u00a2 ").append(line.getText()).append("\n");
            }
            report.append("\n----------------------\n\n");
        }
        return report.toString();
    }

}
