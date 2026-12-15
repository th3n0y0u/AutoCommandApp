import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

public class Flusher {
    private static final int AUTOMATION_INTERVAL_SECONDS = 60;

    private final JFrame window;
    private final JTextField commandField;
    private final JButton validateButton;
    private final JButton runButton;
    private final JButton automateButton;
    private final JButton stopAutomationButton;
    private final JLabel statusLabel;
    private final JTextArea outputArea;
    private List<String> validatedCommand;
    private String validatedInput;
    private CommandWorker activeWorker;

    private Flusher() {
        window = new JFrame("Local Command Runner");
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JLabel description = new JLabel(
                "Enter one supported local command. Validate it before running.");
        description.setBorder(BorderFactory.createEmptyBorder(12, 12, 8, 12));

        commandField = new JTextField(32);
        JPanel commandPanel = new JPanel(new BorderLayout(8, 0));
        commandPanel.setBorder(BorderFactory.createEmptyBorder(0, 12, 8, 12));
        commandPanel.add(new JLabel("Command:"), BorderLayout.WEST);
        commandPanel.add(commandField, BorderLayout.CENTER);

        outputArea = new JTextArea();
        outputArea.setEditable(false);
        outputArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane outputScrollPane = new JScrollPane(outputArea);
        outputScrollPane.setPreferredSize(new Dimension(560, 280));

        validateButton = new JButton("Validate");
        validateButton.addActionListener(event -> validateCommand());
        runButton = new JButton("Run Command");
        runButton.setEnabled(false);
        runButton.addActionListener(event -> startCommand(false));
        automateButton = new JButton("Automate");
        automateButton.setEnabled(false);
        automateButton.addActionListener(event -> startCommand(true));
        stopAutomationButton = new JButton("Stop automation");
        stopAutomationButton.setEnabled(false);
        stopAutomationButton.addActionListener(event -> stopAutomation());
        statusLabel = new JLabel("Allowed: ipconfig, ipconfig /all, ipconfig /flushdns, hostname, whoami.");

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));
        controls.add(validateButton);
        controls.add(runButton);
        controls.add(automateButton);
        controls.add(stopAutomationButton);
        controls.add(statusLabel);

        JPanel header = new JPanel(new BorderLayout());
        header.add(description, BorderLayout.NORTH);
        header.add(commandPanel, BorderLayout.CENTER);

        window.add(header, BorderLayout.NORTH);
        window.add(outputScrollPane, BorderLayout.CENTER);
        window.add(controls, BorderLayout.SOUTH);
        window.pack();
        window.setMinimumSize(new Dimension(600, 300));
        window.setLocationRelativeTo(null);

        commandField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                invalidateValidation();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                invalidateValidation();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                invalidateValidation();
            }
        });
    }

    private void show() {
        window.setVisible(true);
    }

    private void invalidateValidation() {
        validatedCommand = null;
        validatedInput = null;
        runButton.setEnabled(false);
        automateButton.setEnabled(false);
        statusLabel.setText("Command changed; validate it before running.");
    }

    private void validateCommand() {
        String input = commandField.getText().trim();
        List<String> command = resolveAllowedCommand(input);
        if (command == null) {
            validatedCommand = null;
            validatedInput = null;
            runButton.setEnabled(false);
            automateButton.setEnabled(false);
            statusLabel.setText("Unsupported command. Use one of the listed commands.");
            return;
        }

        validatedCommand = command;
        validatedInput = normalize(input);
        runButton.setEnabled(true);
        automateButton.setEnabled(true);
        statusLabel.setText("Valid. Run once or automate every "
                + AUTOMATION_INTERVAL_SECONDS + " seconds.");
    }

    private void startCommand(boolean automated) {
        if (validatedCommand == null
                || !normalize(commandField.getText()).equals(validatedInput)) {
            validateCommand();
            return;
        }

        List<String> command = new java.util.ArrayList<>(validatedCommand);
        validateButton.setEnabled(false);
        runButton.setEnabled(false);
        automateButton.setEnabled(false);
        stopAutomationButton.setEnabled(automated);
        commandField.setEnabled(false);
        activeWorker = new CommandWorker(command, automated);
        activeWorker.execute();
        statusLabel.setText(automated
                ? "Automation active; repeating every " + AUTOMATION_INTERVAL_SECONDS + " seconds."
                : "Running command...");
    }

    private void stopAutomation() {
        if (activeWorker != null && activeWorker.automated) {
            activeWorker.cancel(true);
        }
    }

    private final class CommandWorker extends SwingWorker<Void, String> {
        private final List<String> command;
        private final boolean automated;

        private CommandWorker(List<String> command, boolean automated) {
            this.command = command;
            this.automated = automated;
        }

        @Override
        protected Void doInBackground() throws IOException, InterruptedException {
            int runNumber = 0;
            do {
                runNumber++;
                if (automated) {
                    publish("[AUTOMATION] Run #" + runNumber + ": "
                            + String.join(" ", command));
                } else {
                    publish("> " + String.join(" ", command));
                }

                Process process = new ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .start();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        publish(line);
                    }
                } catch (IOException exception) {
                    process.destroyForcibly();
                    throw exception;
                }

                int exitCode;
                try {
                    exitCode = process.waitFor();
                } catch (InterruptedException exception) {
                    process.destroyForcibly();
                    throw exception;
                }
                publish((automated ? "[AUTOMATION] " : "")
                        + (exitCode == 0 ? "Command completed successfully."
                                : "Command failed with exit code " + exitCode + "."));

                if (automated) {
                    publish("[AUTOMATION] Waiting " + AUTOMATION_INTERVAL_SECONDS
                            + " seconds before the next run. Press Stop automation to end.");
                    Thread.sleep(AUTOMATION_INTERVAL_SECONDS * 1000L);
                }
            } while (automated);
            return null;
        }

        @Override
        protected void process(List<String> lines) {
            for (String line : lines) {
                outputArea.append(line + System.lineSeparator());
            }
        }

        @Override
        protected void done() {
            try {
                get();
                statusLabel.setText("Command completed.");
            } catch (CancellationException exception) {
                outputArea.append("[AUTOMATION] Stopped by user." + System.lineSeparator());
                statusLabel.setText("Automation stopped.");
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                statusLabel.setText("Command was interrupted.");
            } catch (ExecutionException exception) {
                Throwable cause = exception.getCause();
                String message = cause == null ? exception.toString() : cause.toString();
                statusLabel.setText("Could not run command: " + message);
                outputArea.append("Error: " + message + System.lineSeparator());
            } finally {
                activeWorker = null;
                validateButton.setEnabled(true);
                commandField.setEnabled(true);
                stopAutomationButton.setEnabled(false);
                runButton.setEnabled(validatedCommand != null);
                automateButton.setEnabled(validatedCommand != null);
            }
        }
    }

    private List<String> resolveAllowedCommand(String input) {
        String command = normalize(input);
        if (command.equals("ipconfig")) {
            return Arrays.asList("ipconfig.exe");
        }
        if (command.equals("ipconfig /all")) {
            return Arrays.asList("ipconfig.exe", "/all");
        }
        if (command.equals("ipconfig /flushdns")) {
            return Arrays.asList("ipconfig.exe", "/flushdns");
        }
        if (command.equals("hostname")) {
            return Arrays.asList("hostname.exe");
        }
        if (command.equals("whoami")) {
            return Arrays.asList("whoami.exe");
        }
        return null;
    }

    private String normalize(String input) {
        return input.trim().toLowerCase(Locale.ROOT);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Flusher().show());
    }
}
