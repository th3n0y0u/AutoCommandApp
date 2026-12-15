# Local Command Runner

A Java Swing app with a command field, **Validate**, and **Run Command** buttons.
Commands run only after validation and an explicit click; nothing runs on
startup. **Automate** repeatedly runs the validated command every 60 seconds
until **Stop automation** is clicked. The console marks each automated run and
the wait before the next one. The app displays command output and exit status.

For safety, it accepts only these exact local commands: `ipconfig`,
`ipconfig /all`, `ipconfig /flushdns`, `hostname`, and `whoami`. It does not
accept arbitrary CMD input, shell operators, or command chains.

Open the project in VS Code and run `Flusher` to start the app. It requires
Windows because it invokes `ipconfig.exe`.

## Windows EXE

A self-contained Windows app image is available at
`dist/LocalCommandRunner/LocalCommandRunner.exe`. Run the EXE from that folder
and keep the accompanying `app` and `runtime` folders beside it. This is a
portable app image, not an installer.
