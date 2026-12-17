//프로토콜 case문에 들어간 함수 따로 정리해둠
import java.io.IOException;
import java.util.Vector;
import java.util.Random;
import javax.swing.Timer;

public class CatchProtocol {
	private static final int MAX_WRONG_ANSWERS = 3;
	private CatchServer server;
    private Vector<CatchServer.UserService> joinedUsers;
    private boolean countdownStarted = false;
    private int roundNumber = 0;
    private int drawerIndex = 0;
    private String currentWord;
    private Timer roundTimer;
    private Timer gameStartTimer;
    private final Random random = new Random();
    private final String[] words = {"사과", "고양이", "학교", "우산", "피자", "기차", "나무", "토끼"};

    //서버의 참가자 목록을 전달받음
    public CatchProtocol(CatchServer server,
            Vector<CatchServer.UserService> joinedUsers) {
    			this.server = server;
    			this.joinedUsers = joinedUsers; 
    			}

    //게임 참가 요청 처리
    public boolean handleJoin(CatchServer.UserService user,
                              String msg, int maxPlayers) throws IOException {

        String[] args = msg.trim().split("\\s+");

        //프로토콜 형식 검사
        if (args.length != 3 || user.getPlayerId() != -1) {
            user.sendMessage("/JOIN_FAIL INVALID");
            return false;
        }

        String newNickname = args[1];
        int newProfile;

        try {
            newProfile = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            user.sendMessage("/JOIN_FAIL INVALID");
            return false;
        }

        //프로필 번호 검사
        if (newProfile < 1 || newProfile > 4) {
            user.sendMessage("/JOIN_FAIL INVALID");
            return false;
        }

        String failReason = null;
        int newId = -1;

        synchronized (joinedUsers) {

            //닉네임 중복 확인
            for (CatchServer.UserService player : joinedUsers) {
                if (player.getNickname().equals(newNickname)) {
                    failReason = "DUPLICATE";
                    break;
                }
            }

            //최대 참여 인원 확인
            if (failReason == null && joinedUsers.size() >= maxPlayers) {
                failReason = "FULL";
            }

            //참가 가능하면 플레이어 ID 배정
            if (failReason == null) {

                for (int i = 1; i <= maxPlayers; i++) {

                    boolean used = false;

                    for (CatchServer.UserService player : joinedUsers) {
                        if (player.getPlayerId() == i) {
                            used = true;
                            break;
                        }
                    }

                    if (!used) {
                        newId = i;
                        break;
                    }
                }

                if (newId != -1) {
                    //플레이어 정보 저장
                    user.setPlayerInfo(newId, newNickname, newProfile);
                    joinedUsers.add(user);
                } else {
                    failReason = "FULL";
                }
            }
        }

        //참가 거절
        if (failReason != null) {
            user.sendMessage("/JOIN_FAIL " + failReason);
            server.AppendText("참가 거절: " + newNickname
                    + " (" + failReason + ")");
            return false;
        }

        //참가 승인
        user.sendMessage("/JOIN_OK " + user.getPlayerId());

        server.AppendText("참가 승인: " + newNickname
                + " / ID: " + user.getPlayerId()
                + " / 프로필: " + newProfile);
        //참가자 목록 갱신
        sendPlayers();

        return true;
    }
    
    //서버 나가기 요청 처리
    public void handleLeave(CatchServer.UserService user) {
        server.AppendText("참가자 퇴장: "
                + user.getNickname()
                + " / ID: " + user.getPlayerId());
    }
    //대기실 복귀 요청 처리
    public void handleReturnLobby(CatchServer.UserService user) {
        synchronized (joinedUsers) {
            //참가 승인된 사용자만 복귀 가능
            if (!joinedUsers.contains(user)) {
                return;
            }
            //준비 상태 초기화
            user.setReady(false);
        }
        server.AppendText("대기실 복귀: "
                + user.getNickname()
                + " / ID: " + user.getPlayerId());
        //참가자 목록 갱신
        sendPlayers();
    }
    
    //참가자 목록 전송(/PLAYERS)
    //새 참가자가 들어왔을때, 기존 참가자가 나갔을 때
    public void sendPlayers() {
    	StringBuilder sb = new StringBuilder("/PLAYERS ");
    	
    	synchronized (joinedUsers) {
    		countdownStarted = false;
        if (gameStartTimer != null) {
            gameStartTimer.stop();
            gameStartTimer = null;
        }
    		//참가자 목록이 변경되면 전원 준비 취소
    		for (CatchServer.UserService player : joinedUsers) {
    		    player.setReady(false);
    		}
    		for (CatchServer.UserService player : joinedUsers) {
    			if (sb.length() > "/PLAYERS ".length()) {
                    sb.append(";");
                }
    			sb.append(player.getPlayerId()).append(",");
                sb.append(player.getNickname()).append(",");
                sb.append(player.getProfileNumber()).append(",");
                sb.append(0); //점수는 추후 구현
    		
    		}
    		String msg = sb.toString();
    		
    		//모든 참가자에게 목록 전송
            for (CatchServer.UserService player : joinedUsers) {
                try {
                    player.sendMessage(msg);
                } catch (IOException e) {
                    server.AppendText("참가자 목록 전송 실패: "
                            + player.getNickname());
                }
            }
    	}
    }
    

    //플레이어 준비 상태 변경
    public void handleReady(CatchServer.UserService user, String msg) {
        String[] args = msg.split(" ");

        //준비 상태는 0 또는 1만 허용
        if (args.length != 2) {
            return;
        }
        if (!args[1].equals("0") && !args[1].equals("1")) {
            return;
        }

        boolean ready = args[1].equals("1");

        synchronized (joinedUsers) {
            //참가 승인된 사용자만 준비 가능
            if (!joinedUsers.contains(user)) {
                return;
            }

            //서버에 준비 상태 저장
            user.setReady(ready);

            String updateMsg = "/READY_UPDATE "
                    + user.getPlayerId() + " " + args[1];

            //전체 참가자에게 준비 상태 전송
            for (CatchServer.UserService player : joinedUsers) {
                try {
                    player.sendMessage(updateMsg);
                } catch (IOException e) {
                    server.AppendText("준비 상태 전송 실패: "
                            + player.getNickname());
                }
            }
            
          //준비 취소시 시작 상태 초기화
            if (!ready) {
                countdownStarted = false;
                if (gameStartTimer != null) {
                    gameStartTimer.stop();
                    gameStartTimer = null;
                }
            }

            //들어온 참가자가 모두 준비했는지 확인
            boolean allReady = !joinedUsers.isEmpty();

            for (CatchServer.UserService player : joinedUsers) {
                if (!player.isReady()) {
                    allReady = false;
                    break;
                }
            }

            //모두 준비 완료시 게임 시작
            if (allReady && !countdownStarted) {
                countdownStarted = true;
                for (CatchServer.UserService player : joinedUsers) {
                    try {
                        player.sendMessage("/GAME_START");
                    } catch (IOException e) {
                        server.AppendText("GAME_START 전송 실패");
                    }
                }
                // 대기실의 3초 카운트다운이 끝날 때 서버도 첫 라운드를 시작한다.
                gameStartTimer = new Timer(3000, e -> {
                    synchronized (joinedUsers) {
                        if (!countdownStarted || joinedUsers.isEmpty()) return;
                        for (CatchServer.UserService player : joinedUsers) {
                            if (!player.isReady()) return;
                        }
                        gameStartTimer = null;
                        startGame();
                    }
                });
                gameStartTimer.setRepeats(false);
                gameStartTimer.start();
            }
        }
        
   
        
        server.AppendText("준비 상태 변경: "
                + user.getNickname()
                + " / " + (ready ? "Ready" : "Wait"));
    }

    // 준비가 모두 끝나면 서버 기준으로 라운드를 진행한다.
    private void startGame() {
        synchronized (joinedUsers) {
            roundNumber = 0;
            drawerIndex = 0;
            currentWord = null;
            if (roundTimer != null) roundTimer.stop();
            // 새 게임을 시작할 때 이전 게임 점수를 초기화한다.
            for (CatchServer.UserService player : joinedUsers) {
                player.resetScore();
                player.resetInk();
            }
        }
        startNextRound();
    }

    private void startNextRound() {
        final CatchServer.UserService drawer;
        final String word;
        synchronized (joinedUsers) {
            if (joinedUsers.isEmpty()) return;
            if (roundNumber >= joinedUsers.size()) {
                sendGameOver();
                return;
            }
            roundNumber++;
            drawer = joinedUsers.get(drawerIndex % joinedUsers.size());
            drawerIndex++;
            for (CatchServer.UserService player : joinedUsers) {
                player.resetRoundAnswerState();
            }
            currentWord = words[random.nextInt(words.length)];
            word = currentWord;
            broadcast("/ROUND_START " + roundNumber + " " + drawer.getPlayerId()
                    + " " + joinedUsers.size());
            try { drawer.sendMessage("/WORD " + word); }
            catch (IOException e) { server.AppendText("제시어 전송 실패"); }
        }
        server.AppendText("라운드 " + roundNumber + " 시작 / 출제자: " + drawer.getNickname());
        if (roundTimer != null) roundTimer.stop();
        roundTimer = new Timer(60000, e -> finishRoundByTimeout());
        roundTimer.setRepeats(false);
        roundTimer.start();
    }

    public void handleGameMessage(CatchServer.UserService user, String msg) throws IOException {
        String[] args = msg.trim().split("\\s+", 2);
        synchronized (joinedUsers) {
            if (!joinedUsers.contains(user)) return;
            if (args[0].equals("/INK")) {
                if (user.isRoundEliminated()) {
                    user.sendMessage("/INK_FAIL ELIMINATED");
                    return;
                }
                if (currentWord == null) {
                    user.sendMessage("/INK_FAIL NO_ROUND");
                    return;
                }
                CatchServer.UserService drawer =
                        joinedUsers.get((drawerIndex - 1) % joinedUsers.size());
                if (user == drawer) {
                    user.sendMessage("/INK_FAIL DRAWER");
                } else if (!user.useInkOnce()) {
                    user.sendMessage("/INK_FAIL USED");
                } else {
                    String inkMessage = "/INK_USED " + user.getPlayerId() + " 4000";
                    for (CatchServer.UserService player : joinedUsers) {
                        if (player == drawer) continue;
                        try {
                            player.sendMessage(inkMessage);
                        } catch (IOException e) {
                            server.AppendText("먹물 알림 전송 실패: " + player.getNickname());
                        }
                    }
                }
                return;
            }
            if (currentWord == null) return;
            if (user.isChatBlocked() &&
                    (args[0].equals("/CHAT") || args[0].equals("/ANSWER"))) return;
            if (args[0].equals("/DRAW") || args[0].equals("/CLEAR")) {
                CatchServer.UserService drawer = joinedUsers.get((drawerIndex - 1) % joinedUsers.size());
                if (drawer != user) return;
                broadcast(msg);
            } else if (args[0].equals("/CHAT")) {
                if (args.length < 2 || user.isRoundEliminated()) return;
                String filtered = CatchFilter.filter(args[1]);
                broadcast("/CHAT_MSG " + user.getPlayerId() + " " + filtered);
            } else if (args[0].equals("/ANSWER") && args.length == 2) {
                if (user == joinedUsers.get((drawerIndex - 1) % joinedUsers.size())) return;
                if (user.isRoundEliminated()) return;
                if (currentWord.equalsIgnoreCase(args[1].trim())) {
                    if (roundTimer != null) roundTimer.stop();
                    CatchServer.UserService drawer =
                            joinedUsers.get((drawerIndex - 1) % joinedUsers.size());
                    user.addScore(100);
                    drawer.addScore(50);
                    broadcast("/SCORE_UPDATE " + user.getPlayerId() + " " + user.getScore());
                    broadcast("/SCORE_UPDATE " + drawer.getPlayerId() + " " + drawer.getScore());
                    broadcast("/ROUND_END " + currentWord + " " + user.getPlayerId()
                            + " " + user.getScore() + " " + drawer.getScore());
                    currentWord = null;
                    Timer delay = new Timer(2000, e -> startNextRound());
                    delay.setRepeats(false);
                    delay.start();
                } else {
                    int wrongAnswers = user.recordWrongAnswer(MAX_WRONG_ANSWERS);
                    user.sendMessage("/ANSWER_MISS " + user.getPlayerId() + " "
                            + wrongAnswers + " " + MAX_WRONG_ANSWERS);
                    if (wrongAnswers >= MAX_WRONG_ANSWERS) {
                        broadcast("/PLAYER_ELIMINATED " + user.getPlayerId());
                    } else {
                        user.blockChat();
                        user.sendMessage("/CHAT_BLOCK");
                    }
                }
            }
        }
    }

    private void finishRoundByTimeout() {
        synchronized (joinedUsers) {
            if (currentWord == null) return;
            broadcast("/TIMEOUT " + currentWord);
            currentWord = null;
        }
        Timer delay = new Timer(2000, e -> startNextRound());
        delay.setRepeats(false);
        delay.start();
    }

    private void broadcast(String message) {
        for (CatchServer.UserService player : joinedUsers) {
            try { player.sendMessage(message); }
            catch (IOException e) { server.AppendText("게임 메시지 전송 실패: " + player.getNickname()); }
        }
    }

  //게임 종료 및 최종 점수 전송
    public void sendGameOver() {
        if (roundTimer != null) roundTimer.stop();
        currentWord = null;
        StringBuilder sb = new StringBuilder("/GAME_OVER ");
        synchronized (joinedUsers) {
            for (CatchServer.UserService player : joinedUsers) {
                if (sb.length() > "/GAME_OVER ".length()) {
                    sb.append(";");
                }

                int id = player.getPlayerId();

                sb.append(id).append(",");
                sb.append(player.getScore());
            }
            String msg = sb.toString();

            //전체 참가자에게 최종 점수 전송
            for (CatchServer.UserService player : joinedUsers) {
                try {
                    player.sendMessage(msg);
                } catch (IOException e) {
                    server.AppendText("GAME_OVER 전송 실패: "
                            + player.getNickname());
                }
            }
            server.AppendText("게임 종료: " + msg);
        }
    }

}
