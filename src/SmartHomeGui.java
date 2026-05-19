import javax.swing.*;
import java.awt.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.*;
import java.util.stream.*;
import java.util.*;
import java.util.List;

class SmartHomeGUI extends JFrame {

    // UI Status Labels
    private JLabel doorLabel, lightLabel, fanLabel, acLabel, energyLabel, systemStatus;
    private JLabel thermoLabel, cameraLabel; // New Additions
    private JTextArea consoleLog;
    private JButton masterBtn, stopBtn, resumeBtn, scanBtn;

    // --- CONCURRENCY FRAMEWORK (Chapters 1-13) ---
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final ForkJoinPool forkJoinPool = new ForkJoinPool(); // Ch 11: Fork/Join for Cam
    private final Lock doorLock = new ReentrantLock();

    // Ch 4: Map tracking active threads for targeted Interruption
    private final Map<String, Future<?>> activeTasks = new ConcurrentHashMap<>();

    // State parameters
    private volatile boolean isEmergencyMode = false;
    private int currentTemperature = 24;

    public SmartHomeGUI() {
        setupUI();
    }

    private void setupUI() {
        setTitle("Real-Time Smart Home Automation Hub (STIWK3014)");
        setSize(1100, 700);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));

        // TOP PANEL: Matrix Status Monitor Grid
        JPanel statusPanel = new JPanel(new GridLayout(2, 7, 10, 10));
        statusPanel.setBorder(BorderFactory.createTitledBorder("Live System Monitor Matrix"));

        statusPanel.add(new JLabel(" Main Door:")); doorLabel = createLabel("CLOSED", Color.RED); statusPanel.add(doorLabel);
        statusPanel.add(new JLabel(" Lights:")); lightLabel = createLabel("OFF", Color.GRAY); statusPanel.add(lightLabel);
        statusPanel.add(new JLabel(" Fan:")); fanLabel = createLabel("OFF", Color.GRAY); statusPanel.add(fanLabel);
        statusPanel.add(new JLabel(" Air-Cond:")); acLabel = createLabel("OFF", Color.GRAY); statusPanel.add(acLabel);
        statusPanel.add(new JLabel(" Thermostat:")); thermoLabel = createLabel("24°C (IDLE)", Color.BLUE); statusPanel.add(thermoLabel);
        statusPanel.add(new JLabel(" CCTV Cam:")); cameraLabel = createLabel("IDLE", Color.GRAY); statusPanel.add(cameraLabel);
        statusPanel.add(new JLabel(" System Mode:")); systemStatus = createLabel("NORMAL", new Color(0, 150, 0)); statusPanel.add(systemStatus);

        add(statusPanel, BorderLayout.NORTH);

        // CENTER PANEL: Scannable Concurrency Logging Terminal
        consoleLog = new JTextArea();
        consoleLog.setEditable(false);
        consoleLog.setBackground(Color.BLACK);
        consoleLog.setForeground(new Color(50, 255, 50));
        add(new JScrollPane(consoleLog), BorderLayout.CENTER);

        // BOTTOM PANEL: Controls Grid
        JPanel controlPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 8));

        JButton doorBtn = new JButton("Toggle Door");
        doorBtn.addActionListener(e -> toggleDoor());

        JButton lightBtn = new JButton("Toggle Lights");
        lightBtn.addActionListener(e -> toggleDevice("Lights", lightLabel, Color.YELLOW));

        JButton fanBtn = new JButton("Toggle Fan");
        fanBtn.addActionListener(e -> toggleDevice("Fan", fanLabel, new Color(0, 150, 0)));

        JButton acBtn = new JButton("Toggle AC");
        acBtn.addActionListener(e -> toggleDevice("AirCond", acLabel, Color.CYAN));

        JButton thermoBtn = new JButton("Toggle Thermostat");
        thermoBtn.addActionListener(e -> toggleThermostat());

        JButton camBtn = new JButton("CCTV Frame Scan");
        camBtn.addActionListener(e -> runCameraFrameProcessing());

        masterBtn = new JButton("MASTER TRIGGER");
        masterBtn.setBackground(new Color(100, 100, 255)); masterBtn.setForeground(Color.WHITE);
        masterBtn.addActionListener(e -> triggerAllAtOnce());

        scanBtn = new JButton("Dynamic Load Scan");
        scanBtn.addActionListener(e -> runDynamicParallelScan());

        stopBtn = new JButton("EMERGENCY STOP");
        stopBtn.setBackground(Color.RED); stopBtn.setForeground(Color.WHITE);
        stopBtn.addActionListener(e -> emergencyStop());

        resumeBtn = new JButton("RESUME SYSTEM");
        resumeBtn.setBackground(new Color(0, 120, 0)); resumeBtn.setForeground(Color.WHITE);
        resumeBtn.setEnabled(false);
        resumeBtn.addActionListener(e -> resumeSystem());

        // Assembly
        controlPanel.add(doorBtn); controlPanel.add(lightBtn); controlPanel.add(fanBtn);
        controlPanel.add(acBtn); controlPanel.add(thermoBtn); controlPanel.add(camBtn);
        controlPanel.add(masterBtn); controlPanel.add(scanBtn); controlPanel.add(stopBtn);
        controlPanel.add(resumeBtn);

        add(controlPanel, BorderLayout.SOUTH);
    }

    // --- MASTER TRIGGER (ALL AT ONCE) ---
    private void triggerAllAtOnce() {
        if (isEmergencyMode) return;
        log("[Master] Executing bulk concurrent device workflows...");
        toggleDoor();
        if(lightLabel.getText().equals("OFF")) toggleDevice("Lights", lightLabel, Color.YELLOW);
        if(fanLabel.getText().equals("OFF")) toggleDevice("Fan", fanLabel, new Color(0, 150, 0));
        if(acLabel.getText().equals("OFF")) toggleDevice("AirCond", acLabel, Color.CYAN);
        if(thermoLabel.getText().contains("IDLE")) toggleThermostat();
        runCameraFrameProcessing();
        runDynamicParallelScan();
    }

    // --- DOOR CONTROL: REENTRANT LOCK (Ch 7) ---
    private void toggleDoor() {
        if (isEmergencyMode) return;
        executor.submit(() -> {
            if (doorLock.tryLock()) {
                try {
                    boolean isClosed = doorLabel.getText().equals("CLOSED") || doorLabel.getText().equals("HALTED");
                    updateLabel(doorLabel, isClosed ? "OPENING..." : "CLOSING...", Color.ORANGE);
                    Thread.sleep(2000);
                    updateLabel(doorLabel, isClosed ? "OPEN" : "CLOSED", isClosed ? Color.BLUE : Color.RED);
                    log("[Door] Safe structural access transition verified.");
                } catch (InterruptedException e) {
                    log("[Door] Structural thread block aborted safely by InterruptedException.");
                } finally {
                    doorLock.unlock();
                }
            } else {
                log("[Door] Resource conflict blocked execution request safely.");
            }
        });
    }

    // --- STANDARD DEVICE TOGGLE: SYNCHRONIZED (Ch 5) ---
    private synchronized void toggleDevice(String name, JLabel label, Color activeColor) {
        if (isEmergencyMode) return;
        String state = label.getText();
        if (state.equals("OFF") || state.equals("HALTED")) {
            Future<?> task = executor.submit(() -> {
                try {
                    updateLabel(label, "STARTING...", Color.ORANGE);
                    Thread.sleep(1500);
                    updateLabel(label, "ON", activeColor);
                    log("[Device] " + name + " operational execution started.");
                } catch (InterruptedException e) {
                    updateLabel(label, "OFF", Color.GRAY);
                }
            });
            activeTasks.put(name, task);
        } else {
            Future<?> task = activeTasks.remove(name);
            if (task != null) task.cancel(true);
            updateLabel(label, "OFF", Color.GRAY);
            log("[Device] " + name + " shutdown verified.");
        }
    }

    // --- THERMOSTAT CONTROL: LIVE ASYNC WORKER LOOP (Ch 5 Critical Sections) ---
    private synchronized void toggleThermostat() {
        if (isEmergencyMode) return;
        if (activeTasks.containsKey("Thermostat")) {
            Future<?> task = activeTasks.remove("Thermostat");
            if (task != null) task.cancel(true);
            updateLabel(thermoLabel, currentTemperature + "°C (IDLE)", Color.BLUE);
            log("[Thermostat] Processing run-loop decoupled.");
        } else {
            Future<?> task = executor.submit(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        updateLabel(thermoLabel, currentTemperature + "°C (REGULATING)", new Color(255, 140, 0));
                        log("[Thermostat] Live environment temperature poll: reading " + currentTemperature + "°C");
                        Thread.sleep(3000);
                        // Mimic slight variance environment check
                        currentTemperature = new Random().nextBoolean() ? currentTemperature + 1 : currentTemperature - 1;
                        if(currentTemperature > 28) currentTemperature = 24; // boundary limit checking
                    }
                } catch (InterruptedException e) {
                    updateLabel(thermoLabel, currentTemperature + "°C (IDLE)", Color.BLUE);
                }
            });
            activeTasks.put("Thermostat", task);
        }
    }

    // --- SECURITY CAMERA: FORK/JOIN FRAMEWORK PARALLEL DECOMPOSITION (Ch 11) ---
    private void runCameraFrameProcessing() {
        if (isEmergencyMode) return;
        executor.submit(() -> {
            updateLabel(cameraLabel, "FILTERING FRAMES...", Color.ORANGE);
            log("[CCTV] Capturing continuous raw input frame matrix...");

            long startTime = System.currentTimeMillis();
            // ForkJoin call mimicking image data split mapping
            CameraFilterTask rootTask = new CameraFilterTask(0, 1000);
            forkJoinPool.invoke(rootTask);

            long endTime = System.currentTimeMillis();
            updateLabel(cameraLabel, "LIVE FEED FEEDING", new Color(0, 150, 0));
            log("[CCTV] Parallel multi-core subtask matrix processing wrapped up in: " + (endTime - startTime) + "ms");
        });
    }

    // --- PARALLEL LOAD SCAN: REDUCTION PIPELINE (Ch 12) ---
    private void runDynamicParallelScan() {
        if (isEmergencyMode) return;
        executor.submit(() -> {
            log("[Scan] Running dynamic stream dataset decomposition pipelines...");
            Random rand = new Random();
            List<Integer> readings = Stream.generate(() -> rand.nextInt(500))
                    .limit(50000)
                    .collect(Collectors.toList());

            long total = readings.parallelStream()
                    .filter(p -> p > 250)
                    .mapToLong(p -> p / 5)
                    .sum();

            updateLabel(energyLabel, total + "W", Color.BLUE);
            log("[Scan] Reduction operation calculations updated: " + total + "W");
        });
    }

    // --- EMERGENCY STOP: VOLATILE SAFE-GATE & CANCELLATION (Ch 4) ---
    private void emergencyStop() {
        isEmergencyMode = true;
        log("[!!!] CRITICAL HARDWARE ALERT: EMERGENCY INTERRUPT COMMAND ISSUED.");

        // Interrupt every tracked worker execution profile
        activeTasks.forEach((name, task) -> task.cancel(true));
        activeTasks.clear();

        // Immediate interface synchronization drop
        updateLabel(systemStatus, "EMERGENCY HALT", Color.RED);
        updateLabel(doorLabel, "HALTED", Color.BLACK);
        updateLabel(lightLabel, "HALTED", Color.BLACK);
        updateLabel(fanLabel, "HALTED", Color.BLACK);
        updateLabel(acLabel, "HALTED", Color.BLACK);
        updateLabel(thermoLabel, "HALTED (OFFLINE)", Color.BLACK);
        updateLabel(cameraLabel, "HALTED (OFFLINE)", Color.BLACK);

        stopBtn.setEnabled(false);
        resumeBtn.setEnabled(true);
        masterBtn.setEnabled(false);
        scanBtn.setEnabled(false);
    }

    // --- RESUME SYSTEM STATE ---
    private void resumeSystem() {
        log("[System] Validating environmental controls. Resetting core active flags...");
        isEmergencyMode = false;

        updateLabel(systemStatus, "NORMAL", new Color(0, 150, 0));
        updateLabel(doorLabel, "CLOSED", Color.RED);
        updateLabel(lightLabel, "OFF", Color.GRAY);
        updateLabel(fanLabel, "OFF", Color.GRAY);
        updateLabel(acLabel, "OFF", Color.GRAY);
        updateLabel(thermoLabel, currentTemperature + "°C (IDLE)", Color.BLUE);
        updateLabel(cameraLabel, "IDLE", Color.GRAY);

        stopBtn.setEnabled(true);
        resumeBtn.setEnabled(false);
        masterBtn.setEnabled(true);
        scanBtn.setEnabled(true);
        log("[System] Core framework execution pathways completely restored.");
    }

    // UI Formatting Helpers
    private JLabel createLabel(String text, Color color) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(new Font("Arial", Font.BOLD, 12));
        return l;
    }

    private void log(String msg) {
        SwingUtilities.invokeLater(() -> {
            consoleLog.append(msg + "\n");
            consoleLog.setCaretPosition(consoleLog.getDocument().getLength());
        });
    }

    private void updateLabel(JLabel label, String text, Color color) {
        SwingUtilities.invokeLater(() -> {
            label.setText(text);
            label.setForeground(color);
        });
    }

    // --- CH 11 IMPLEMENTATION: CAM TASK RECURSIVE DECOMPOSITION ---
    private static class CameraFilterTask extends RecursiveAction {
        private static final int THRESHOLD = 200;
        private final int start;
        private final int end;

        public CameraFilterTask(int start, int end) {
            this.start = start;
            this.end = end;
        }

        @Override
        protected void compute() {
            if ((end - start) <= THRESHOLD) {
                // Base workload calculation logic mimicking image frame filter application
                try { Thread.sleep(50); } catch (InterruptedException ignored) {}
            } else {
                int mid = (start + end) / 2;
                CameraFilterTask left = new CameraFilterTask(start, mid);
                CameraFilterTask right = new CameraFilterTask(mid, end);
                invokeAll(left, right); // Fork and Join implementation execution pathways
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SmartHomeGUI().setVisible(true));
    }
}