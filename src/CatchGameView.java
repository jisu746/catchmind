import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Image;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.BorderFactory;

public class CatchGameView extends JFrame {

    private JPanel contentPane;
    private JTextArea chatArea;
    private JTextField txtChat;

    //채팅 금지 관련 변수
    private boolean chatBlocked = false;
    private javax.swing.Timer chatPenaltyTimer;

    private final java.util.Map<Integer, String> chatNames = new java.util.HashMap<>();
    private java.util.function.Consumer<String> chatSender;

    public void setChatMessageSender(java.util.function.Consumer<String> sender) {
        if (sender == null) throw new IllegalArgumentException("송신 함수를 지정해주세요.");
        chatSender = sender;
    }

    // /PLAYERS 수신 시 ID와 닉네임을 등록한다.
    public void setChatPlayerName(int id, String name) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> setChatPlayerName(id, name));
            return;
        }
        chatNames.put(id, name);
    }

    // ListenNetwork에서 호출할 수 있도록 UI 변경은 EDT에 전달
    public void AppendText(String message) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> AppendText(message));
            return;
        }
        chatArea.append(message + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    //오답 제출 시 5초간 채팅 금지
    private void blockChat() {
        chatBlocked = true;
        txtChat.setEditable(false);
        AppendText("[안내] 오답입니다. 5초간 채팅이 금지됩니다.");
        //기존 채팅 금지 타이머가 있으면 정지
        if (chatPenaltyTimer != null) {
            chatPenaltyTimer.stop();
        }
        //5초 후 채팅 금지 해제
        chatPenaltyTimer = new javax.swing.Timer(5000, e -> {
            chatBlocked = false;
            txtChat.setEditable(!roundEliminated);
            if (!roundEliminated) {
                AppendText("[안내] 채팅 금지가 해제되었습니다.");
                txtChat.requestFocusInWindow();
            }
        });
        chatPenaltyTimer.setRepeats(false);
        chatPenaltyTimer.start();
    }


    // 서버 수신 스레드에서 /CHAT_MSG 보낸ID 내용 한 줄을 넘긴다.
    public boolean receiveChatMessage(String message) {
        if (message == null) return false;
        String[] parts = message.trim().split("\\s+", 3);
        if (parts.length != 3 || !parts[0].equals("/CHAT_MSG")) return false;
        try {
            final int id = Integer.parseInt(parts[1]);
            if (id < 1 || parts[2].isEmpty()) return false;
            final String body = parts[2];
            javax.swing.SwingUtilities.invokeLater(() ->
                    AppendText(chatNames.getOrDefault(id, "Player " + id) + " : " + body));
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private class ChatAction implements java.awt.event.ActionListener {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) {
            String input = txtChat.getText().trim();
            if (input.isEmpty()) return;
            if (roundEliminated) {
                txtChat.setText("");
                AppendText("[안내] 이번 라운드에서 탈락했습니다. 채팅이 제한됩니다.");
                return;
            }
            if (chatBlocked) {
                txtChat.setText("");
                AppendText("[안내] 오답으로 인해 잠시 채팅이 제한됩니다.");
                return;
            }
            if (input.indexOf('\n') >= 0 || input.indexOf('\r') >= 0) {
                AppendText("[안내] 한 줄씩 입력해주세요.");
                return;
            }
            String command;
            if (input.equals("/정답")) {
                AppendText("[안내] /정답 사과 처럼 입력해주세요.");
                return;
            } else if (input.startsWith("/정답 ")) {
                String answer = input.substring(4).trim();
                if (answer.isEmpty()) return;
                if (!roundRunning) {
                    AppendText("[안내] 라운드 진행 중에 정답을 제출해주세요.");
                    return;
                }
                command = "/ANSWER " + answer;
            } else {
                command = "/CHAT " + input;
            }
            try {
                chatSender.accept(command);
                txtChat.setText("");
                txtChat.requestFocusInWindow();
            } catch (RuntimeException error) {
                // 전송 실패 시 입력을 보존하여 다시 보낼 수 있게 한다.
                AppendText("[전송 실패] 연결 상태를 확인해주세요.");
            }
        }
    }

    private static final int ROUND_SECONDS = 60;
    private int totalRounds = 4;
    private int roundNumber;
    private int remainingSeconds = ROUND_SECONDS;
    private long roundDeadline;
    private boolean roundRunning;
    private String roundAnswer;
    private final boolean onlineGame;
    private final int myProfile;
    private JLabel lblRound;
    private JLabel lblWord;
    private JLabel lblSeconds;
    private JLabel[] playerRows = new JLabel[4];
    private JLabel[] playerProfiles = new JLabel[4];
    private JLabel[] playerInfoLabels = new JLabel[4];
    private int drawerPlayerId = -1;
    private javax.swing.Timer roundTimer;
    private javax.swing.Timer inkOverlayTimer;
    private JButton btnInk;
    private boolean inkUsed;
    private boolean inkRequestPending;
    private boolean roundEliminated;
    private final java.util.Set<Integer> eliminatedPlayers = new java.util.HashSet<>();
    private final int[] playerProfileNumbers = new int[4];

    // 향후 /WORD 또는 /TIMEOUT의 정답을 전달한다. 서버 연결 전에는 정답 미설정
    public void setRoundAnswer(String answer) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> setRoundAnswer(answer));
            return;
        }
        roundAnswer = answer;
    }

    // 정답 판정 후 호출하면 시간이 남아 있어도 라운드를 한 번만 종료한다
    public void finishRound(String answer) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> finishRound(answer));
            return;
        }
        if (!roundRunning) return;
        roundRunning = false;
        roundTimer.stop();
        updateInkButton();
        drawingPanel.setDrawingAllowed(false);
        lblWord.setText(answer == null || answer.trim().isEmpty()
                ? "시간 종료" : "정답 : " + answer);
    }

    // 대기실에서 사용한 Timer + ActionListener 방식을 게임 타이머에도 적용
    private class RoundTimerAction implements java.awt.event.ActionListener {
        @Override public void actionPerformed(java.awt.event.ActionEvent e) {
            long remaining = roundDeadline - System.nanoTime();
            remainingSeconds = (int) Math.max(0,
                    (remaining + 999_999_999L) / 1_000_000_000L);
            updateTimeDisplay();
            if (remainingSeconds == 0) finishRound(roundAnswer);
        }
    }

    private void updateTimeDisplay() {
        lblSeconds.setText(remainingSeconds + "초");
        lblSeconds.setForeground(remainingSeconds <= 10
                ? new Color(210, 48, 42) : new Color(76, 47, 39));
        contentPane.repaint();
    }

    @Override
    public void dispose() {
        if (roundTimer != null) roundTimer.stop();
        if (chatPenaltyTimer != null) chatPenaltyTimer.stop();
        if (inkOverlayTimer != null) inkOverlayTimer.stop();
        if (drawingPanel != null) drawingPanel.setInkOverlay(null, false);
        roundRunning = false;
        // 재게임 때 다음 /ROUND_START가 이전(닫힌) 화면으로 전달되지 않게 해제
        if (onlineGame) {
            CatchClient client = CatchClient.getInstance();
            client.setGameListener(null);
            client.setPlayersListener(null);
        }
        super.dispose();
    }

    private CatchDrawingPanel drawingPanel;
    private JButton[] toolButtons = new JButton[8];
    private int selectedColorTool = 2;

    private void updateToolSelection(int activeTool) {
        for (int i = 0; i < toolButtons.length; i++) {
            JButton button = toolButtons[i];
            if (button == null) continue;
            boolean active = i == activeTool || i == selectedColorTool;
            button.setBorder(BorderFactory.createLineBorder(
                    new Color(139, 90, 55), 2));
            button.setBorderPainted(active);
            button.repaint();
        }
    }

    // 기존 서버 송신 함수와 연결한다. 실제 write/flush는 EDT 밖에서 처리
    public void setDrawingMessageSender(java.util.function.Consumer<String> sender) {
        drawingPanel.setMessageSender(sender);
    }

    public boolean receiveDrawingMessage(String message) {
        return drawingPanel.receiveMessage(message);
    }

    // /ROUND_START의 출제자와 본인의 ID를 비교한 결과를 전달한다.
    public void setDrawingAllowed(boolean allowed) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> setDrawingAllowed(allowed));
            return;
        }
        drawingPanel.setDrawingAllowed(allowed);
    }

    //이미지 크기 조절
    private ImageIcon loadImage(String name, int width, int height) {
        ImageIcon icon = new ImageIcon(
                getClass().getResource("/images/" + name)
        );

        Image image = icon.getImage().getScaledInstance(
                width, height, Image.SCALE_REPLICATE
        );

        return new ImageIcon(image);
    }

    public CatchGameView(String username, int profile) {
        this.onlineGame = username != null;
        this.myProfile = profile;

        setTitle("캐치캐치 게임");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setBounds(100, 100, 1100, 650);
        setLocationRelativeTo(null);

        //전체 배경
        contentPane = new JPanel() {
            private Image background = new ImageIcon(
                    getClass().getResource("/images/gamepanel.png")
            ).getImage();

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                g.drawImage(background, 0, 0,
                        getWidth(), getHeight(), this);
            }

        };

        contentPane.setLayout(null);
        setContentPane(contentPane);

        //게임 제목
        JLabel lblTitle = new JLabel(
                loadImage("캐치캐치로고.png", 160, 54)
        );
        lblTitle.setBounds(32, 42, 160, 54);
        contentPane.add(lblTitle);

        //라운드 표시, 라운드는 플레이어 수만큼 진행 
        lblRound = new JLabel("Round 1/4");
        lblRound.setFont(new Font("맑은 고딕", Font.BOLD, 19));
        lblRound.setHorizontalAlignment(SwingConstants.CENTER);
        lblRound.setForeground(new Color(80, 55, 48));
        lblRound.setBounds(32, 108, 185, 35);
        contentPane.add(lblRound);

        //참가자 목록
        JPanel playerPanel = new JPanel() {
            private Image background = loadImage(
                    "game-ui-players.png", 205, 395
            ).getImage();

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                g.drawImage(background, 0, 0,
                        getWidth(), getHeight(), this);
            }
        };

        playerPanel.setLayout(null);
        playerPanel.setBounds(28, 168, 205, 395);
        contentPane.add(playerPanel);

      //플레이어수 변수로 관리
        for (int i = 0; i < 4; i++) {

            //참가자 목록 배경
            JLabel player = new JLabel(
                    loadImage("game-ui-player-row.png", 160, 64)
            );
            playerRows[i] = player;

            player.setLayout(null);
            player.setBounds(23, 65 + i * 76, 160, 64);
            playerPanel.add(player);

            //프로필 이미지 (임시로 1~4번 순서대로 표시)
            JLabel lblProfile = new JLabel(
                    loadImage("lobby-chracter" + (i + 1) + ".png", 35, 45)
            );
            playerProfiles[i] = lblProfile;

            lblProfile.setBounds(10, 9, 35, 45);
            player.add(lblProfile);

            //닉네임 및 점수
            JLabel lblPlayerInfo = new JLabel(
                    ""
            );
            playerInfoLabels[i] = lblPlayerInfo;

            lblPlayerInfo.setFont(new Font("맑은 고딕", Font.BOLD, 12));
            lblPlayerInfo.setForeground(new Color(75, 48, 40));
            lblPlayerInfo.setBounds(53, 10, 100, 45);
            player.add(lblPlayerInfo);
            player.setVisible(false);
        }

        //그림판 외부 영역
        JPanel boardPanel = new JPanel();
        boardPanel.setLayout(null);
        boardPanel.setBounds(250, 86, 580, 488);
        boardPanel.setBackground(new Color(247, 231, 202));
        boardPanel.setBorder(
                BorderFactory.createLineBorder(
                        new Color(174, 126, 87), 3)
        );
        contentPane.add(boardPanel);

        //제시어 ??? 이후에 변수로 변경 예정
        lblWord = new JLabel(
                "제시어 : ???",
                loadImage("game-ui-round.png", 260, 52),
                SwingConstants.CENTER
        );

        lblWord.setHorizontalTextPosition(SwingConstants.CENTER);
        lblWord.setVerticalTextPosition(SwingConstants.CENTER);
        lblWord.setFont(new Font("맑은 고딕", Font.BOLD, 15));
        lblWord.setForeground(new Color(76, 47, 39));
        lblWord.setBounds(155, 13, 270, 52);
        boardPanel.add(lblWord);

        //타이머 바 배경
        JLabel lblTimerTrack = new JLabel(
                loadImage("game-ui-timer-track.png", 18, 300)
        );
        lblTimerTrack.setBounds(26, 94, 18, 300);
        boardPanel.add(lblTimerTrack);

        // 시간 막대
        JPanel timeFill = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                int height = (int) Math.round(278.0 * remainingSeconds / ROUND_SECONDS);
                g.setColor(remainingSeconds <= 10
                        ? new Color(210, 48, 42) : new Color(165, 59, 100));
                g.fillRect(0, 278 - height, 8, height);
            }
        };
        timeFill.setOpaque(false);
        timeFill.setBounds(31, 105, 8, 278);
        boardPanel.add(timeFill);
        boardPanel.setComponentZOrder(timeFill, 0);

        lblSeconds = new JLabel("60초", SwingConstants.CENTER);
        lblSeconds.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        lblSeconds.setBounds(9, 66, 52, 24);
        boardPanel.add(lblSeconds);

        //마우스 이벤트와 paintComponent를 활용하는 그림판
        drawingPanel = new CatchDrawingPanel();
        drawingPanel.setBounds(58, 82, 503, 330);
        drawingPanel.setBackground(new Color(255, 250, 239));
        drawingPanel.setBorder(
                BorderFactory.createLineBorder(
                        new Color(218, 188, 149), 2)
        );
        boardPanel.add(drawingPanel);

        drawingPanel.setInkOverlay(loadImage("ink_splat.png", 499, 326).getImage(), false);

        //그림 도구
        JPanel toolPanel = new JPanel();
        toolPanel.setLayout(null);
        toolPanel.setBounds(95, 425, 390, 50);
        toolPanel.setBackground(new Color(226, 192, 151));
        toolPanel.setBorder(
                BorderFactory.createLineBorder(
                        new Color(163, 115, 79), 2)
        );
        boardPanel.add(toolPanel);

        btnInk = new JButton(loadImage("game-ui-ink.png", 36, 36));
        btnInk.setBounds(506, 428, 44, 44);
        btnInk.setContentAreaFilled(false);
        btnInk.setBorderPainted(false);
        btnInk.setFocusPainted(false);
        btnInk.setEnabled(false);
        btnInk.addActionListener(e -> useInkItem());
        boardPanel.add(btnInk);

        //그림 도구 버튼 이미지 목록
        String[] toolImages = {
                "game-ui-pencil.png",
                "game-ui-eraser.png",
                "game-ui-color-black.png",
                "game-ui-color-pink.png",
                "game-ui-color-red.png",
                "game-ui-color-orange.png",
                "game-ui-color-green.png",
                "game-ui-color-blue.png"
        };

        //하단 도구 8개를 각각 JButton으로 생성
        for (int i = 0; i < toolImages.length; i++) {

            JButton btnTool = new JButton(
                    loadImage(toolImages[i], 36, 36)
            );

            btnTool.setBounds(12 + i * 47, 7, 36, 36);
            btnTool.setContentAreaFilled(false);
            btnTool.setBorderPainted(false);
            btnTool.setFocusPainted(false);

            toolButtons[i] = btnTool;
            toolPanel.add(btnTool);

            final int toolNumber = i;
            String[] toolNames = {"연필", "지우개", "검정", "분홍", "빨강", "주황", "초록", "파랑"};
            btnTool.setToolTipText(toolNames[i]);
            btnTool.addActionListener(new java.awt.event.ActionListener() {
                @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                    if (toolNumber == 0) drawingPanel.selectPencil();
                    else if (toolNumber == 1) drawingPanel.selectEraser();
                    else {
                        drawingPanel.selectColor(toolNumber - 1);
                        selectedColorTool = toolNumber;
                    }
                    updateToolSelection(toolNumber == 1 ? 1 : 0);
                }
            });
        }

        updateToolSelection(0);

        // /CLEAR 명령을 보내는 전체 지우기 버튼.
        final ImageIcon clearBox = loadImage("game-ui-round.png", 112, 52);
        JButton btnClear = new JButton("전체 지우기") {
            @Override
            protected void paintComponent(Graphics g) {
                // 제시어 박스와 동일한 이미지, 글꼴, 색상을 직접 그린다.
                clearBox.paintIcon(this, g, 0, 0);
                g.setFont(lblWord.getFont());
                g.setColor(lblWord.getForeground());
                java.awt.FontMetrics metrics = g.getFontMetrics();
                g.drawString(getText(),
                        (getWidth() - metrics.stringWidth(getText())) / 2,
                        (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            }
        };
        btnClear.setContentAreaFilled(false);
        btnClear.setBorderPainted(false);
        btnClear.setFocusPainted(false);
        btnClear.setBounds(449, 13, 112, 52);
        btnClear.addActionListener(e -> drawingPanel.requestClear());
        boardPanel.add(btnClear);

        //채팅창 배경
        JPanel chatPanel = new JPanel() {
            private Image background = loadImage(
                    "game-ui-chat.png", 210, 478
            ).getImage();

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                g.drawImage(background, 0, 0,
                        getWidth(), getHeight(), this);
            }
        };

        chatPanel.setLayout(null);
        chatPanel.setBounds(850, 87, 210, 478);
        contentPane.add(chatPanel);

        //채팅 내역
        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setOpaque(false);

        JScrollPane scrollPane = new JScrollPane(chatArea);
        scrollPane.setBounds(12, 16, 186, 382);
        scrollPane.setBorder(null);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        chatPanel.add(scrollPane);

        //채팅 입력 이미지
        JLabel lblChatInput = new JLabel(
                loadImage("game-ui-chat-input.png", 194, 43)
        );
        lblChatInput.setLayout(null);
        lblChatInput.setBounds(8, 430, 194, 43);
        chatPanel.add(lblChatInput);

        //채팅 입력
        txtChat = new JTextField();
        txtChat.setBounds(12, 8, 170, 27);
        txtChat.setOpaque(false);
        txtChat.setBorder(null);
        lblChatInput.add(txtChat);
        chatArea.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
        chatArea.setForeground(new Color(76, 47, 39));
        txtChat.setFont(chatArea.getFont());
        txtChat.setForeground(chatArea.getForeground());
        txtChat.setToolTipText("Enter로 채팅 / 정답은 /정답 단어");
        txtChat.addActionListener(new ChatAction());
        chatNames.put(CatchClient.getInstance().getPlayerId(),
                username == null ? "나" : username);
        AppendText("[안내] Enter로 채팅을 보낼 수 있어요.");
        AppendText("[안내] 정답은 /정답 사과 처럼 입력해주세요.");
        // 서버 메시지 리스너 등록 즉시 대기 중인 /ROUND_START가 전달될 수 있으므로
        // 콜백에서 사용하는 타이머를 리스너보다 먼저 만든다.
        roundTimer = new javax.swing.Timer(200, new RoundTimerAction());

        if (onlineGame) {
            setChatMessageSender(message -> {
                try { CatchClient.getInstance().sendMessage(message); }
                catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
            });
            CatchClient client = CatchClient.getInstance();
            drawingPanel.setMessageSender(message -> {
                try { client.sendMessage(message); }
                catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
            });
            client.setPlayersListener(message -> {
                String data = message.substring("/PLAYERS".length()).trim();
                updateGamePlayers(data);
            });
            String initialPlayers = client.getPlayersMessage();
            if (initialPlayers.startsWith("/PLAYERS"))
                updateGamePlayers(initialPlayers.substring("/PLAYERS".length()).trim());
            client.setGameListener(message -> handleGameMessage(message));
            client.setGameOverListener(message -> {
                new CatchRankingView(message);
                dispose();
            });
            AppendText("[안내] 서버에 연결되었습니다.");
        }

        setVisible(true);
    }

    private void handleGameMessage(String message) {
        String[] args = message.trim().split("\\s+", 2);
        if (args.length == 0) return;
        switch (args[0]) {
            case "/ROUND_START": {
                String[] fields = message.trim().split("\\s+");
                if (fields.length != 4) return;
                int round, drawer, total;
                try {
                    round = Integer.parseInt(fields[1]);
                    drawer = Integer.parseInt(fields[2]);
                    total = Integer.parseInt(fields[3]);
                }
                catch (NumberFormatException ex) { return; }
                if (total < 1 || round < 1 || round > total) return;
                if (roundTimer.isRunning()) roundTimer.stop();
                        resetRoundEliminations();
                roundNumber = round;
                totalRounds = total;
                drawerPlayerId = drawer;
                refreshActivePlayer();
                roundRunning = true;
                updateInkButton();
                roundAnswer = null;
                remainingSeconds = ROUND_SECONDS;
                lblRound.setText("Round " + roundNumber + "/" + totalRounds);
                lblWord.setText("제시어 : ???");
                drawingPanel.receiveMessage("/CLEAR");
                drawingPanel.setDrawingAllowed(drawer == CatchClient.getInstance().getPlayerId());
                roundDeadline = System.nanoTime() + ROUND_SECONDS * 1_000_000_000L;
                updateTimeDisplay();
                roundTimer.start();
                AppendText("[안내] " + (drawer == CatchClient.getInstance().getPlayerId() ? "내가 그림을 그립니다." : "출제자가 그림을 그리고 있어요."));
                break;
            }
            case "/WORD":
                if (args.length == 2) { roundAnswer = args[1]; lblWord.setText("제시어 : " + args[1]); }
                break;
            case "/DRAW": case "/CLEAR":
                drawingPanel.receiveMessage(message);
                break;
            case "/CHAT_MSG":
                receiveChatMessage(message);
                break;
            case "/CHAT_BLOCK":
                blockChat();
                break;
            case "/TIMEOUT":
                finishRound(args.length == 2 ? args[1] : null);
                break;
            case "/ROUND_END": {
                String[] fields = message.trim().split("\\s+");
                finishRound(fields.length > 1 ? fields[1] : null);
                break;
            }
            case "/SCORE_UPDATE":
                updatePlayerScore(message);
                break;
            case "/INK_USED": {
                String[] fields = message.trim().split("\\s+");
                if (fields.length != 3) return;
                try {
                    int userId = Integer.parseInt(fields[1]);
                    int duration = Integer.parseInt(fields[2]);
                    if (duration <= 0) return;
                    if (userId == CatchClient.getInstance().getPlayerId()) {
                        inkUsed = true;
                        inkRequestPending = false;
                        updateInkButton();
                    } else if (userId != drawerPlayerId) {
                        showInkOverlay(duration);
                    }
                    AppendText("[안내] " + chatNames.getOrDefault(userId, "한 참가자")
                            + "가 먹물을 사용했습니다.");
                } catch (NumberFormatException ignored) { }
                break;
            }
            case "/INK_FAIL":
                inkRequestPending = false;
                updateInkButton();
                if (args.length == 2 && "DRAWER".equals(args[1]))
                    AppendText("[안내] 출제자는 먹물을 사용할 수 없습니다.");
                else if (args.length == 2 && "USED".equals(args[1])) {
                    inkUsed = true;
                    updateInkButton();
                    AppendText("[안내] 먹물은 한 게임에 한 번만 사용할 수 있습니다.");
                } else if (args.length == 2 && "NO_ROUND".equals(args[1]))
                    AppendText("[안내] 라운드가 진행 중일 때만 먹물을 사용할 수 있습니다.");
                else if (args.length == 2 && "ELIMINATED".equals(args[1]))
                    AppendText("[안내] 이번 라운드 탈락자는 먹물을 사용할 수 없습니다.");
                break;
            case "/ANSWER_MISS": {
                String[] fields = message.trim().split("\\s+");
                if (fields.length != 4) return;
                try {
                    int playerId = Integer.parseInt(fields[1]);
                    int wrongCount = Integer.parseInt(fields[2]);
                    int limit = Integer.parseInt(fields[3]);
                    if (playerId == CatchClient.getInstance().getPlayerId()) {
                        AppendText("[오답] " + wrongCount + "/" + limit + "회");
                    }
                } catch (NumberFormatException ignored) { }
                break;
            }
            case "/PLAYER_ELIMINATED": {
                String[] fields = message.trim().split("\\s+");
                if (fields.length != 2) return;
                try {
                    int playerId = Integer.parseInt(fields[1]);
                    if (playerId < 1 || playerId > playerRows.length) return;
                    eliminatedPlayers.add(playerId);
                    refreshPlayerProfile(playerId - 1);
                    if (playerId == CatchClient.getInstance().getPlayerId()) {
                        roundEliminated = true;
                        AppendText("[안내] 이번 라운드에서 탈락했습니다. 채팅이 제한됩니다.");
                    } else {
                        AppendText(chatNames.getOrDefault(playerId, "Player " + playerId)
                                + "님이 이번 라운드에서 탈락했습니다.");
                    }
                } catch (NumberFormatException ignored) { }
                break;
            }
            default: break;
        }
    }

    private void resetRoundEliminations() {
        roundEliminated = false;
        eliminatedPlayers.clear();
        for (int i = 0; i < playerProfileNumbers.length; i++) {
            refreshPlayerProfile(i);
        }
        contentPane.repaint();
    }

    private void refreshPlayerProfile(int index) {
        int profile = playerProfileNumbers[index];
        if (profile < 1 || profile > 4 || playerProfiles[index] == null) return;
        ImageIcon icon = loadImage("lobby-chracter" + profile + ".png", 35, 45);
        if (eliminatedPlayers.contains(index + 1)) {
            Image grayIcon = javax.swing.GrayFilter.createDisabledImage(icon.getImage());
            playerProfiles[index].setIcon(new ImageIcon(grayIcon));
        } else {
            playerProfiles[index].setIcon(icon);
        }
    }

    private void useInkItem() {
        if (!onlineGame || roundEliminated || !roundRunning || inkUsed || inkRequestPending
                || drawerPlayerId == CatchClient.getInstance().getPlayerId()) return;
        inkRequestPending = true;
        updateInkButton();
        try {
            CatchClient.getInstance().sendMessage("/INK");
        } catch (java.io.IOException e) {
            inkRequestPending = false;
            updateInkButton();
            AppendText("[전송 실패] 먹물 사용 요청을 보내지 못했습니다.");
        }
    }

    private void updateInkButton() {
        if (btnInk == null) return;
        boolean isDrawer = onlineGame
                && drawerPlayerId == CatchClient.getInstance().getPlayerId();
        btnInk.setEnabled(onlineGame && roundRunning && !roundEliminated && !isDrawer
                && !inkUsed && !inkRequestPending);
    }

    private void showInkOverlay(int duration) {
        drawingPanel.setInkOverlay(loadImage("ink_splat.png", 499, 326).getImage(), true);
        if (inkOverlayTimer != null) inkOverlayTimer.stop();
        inkOverlayTimer = new javax.swing.Timer(duration, e ->
                drawingPanel.setInkOverlay(null, false));
        inkOverlayTimer.setRepeats(false);
        inkOverlayTimer.start();
    }

    private void updateGamePlayers(String data) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> updateGamePlayers(data));
            return;
        }
        for (JLabel row : playerRows) if (row != null) row.setVisible(false);
        if (!data.isEmpty()) {
            for (String player : data.split(";")) {
                String[] fields = player.split(",");
                if (fields.length < 4) continue;
                try {
                    int id = Integer.parseInt(fields[0]);
                    int profile = Integer.parseInt(fields[2]);
                    int score = Integer.parseInt(fields[3]);
                    if (id < 1 || id > playerRows.length || profile < 1 || profile > 4) continue;
                    int index = id - 1;
                    setChatPlayerName(id, fields[1]);
                    playerProfileNumbers[index] = profile;
                    refreshPlayerProfile(index);
                    playerInfoLabels[index].setText("<html>" + fields[1] + "<br>점수 " + score + "</html>");
                    playerRows[index].setVisible(true);
                } catch (NumberFormatException ignored) { }
            }
        }
        refreshActivePlayer();
    }

    private void updatePlayerScore(String message) {
        String[] fields = message.trim().split("\\s+");
        if (fields.length != 3) return;
        try {
            int id = Integer.parseInt(fields[1]);
            int score = Integer.parseInt(fields[2]);
            if (id < 1 || id > playerInfoLabels.length) return;
            String nickname = chatNames.getOrDefault(id, "Player " + id);
            playerInfoLabels[id - 1].setText("<html>" + nickname + "<br>점수 " + score + "</html>");
            AppendText("[점수 갱신] " + nickname + " : " + score + "점");
        } catch (NumberFormatException ignored) { }
    }

    private void refreshActivePlayer() {
        if (playerRows[0] == null) return;
        for (int i = 0; i < playerRows.length; i++) {
            playerRows[i].setIcon(loadImage(i + 1 == drawerPlayerId
                    ? "game-ui-player-active.png" : "game-ui-player-row.png", 160, 64));
        }
    }
}
