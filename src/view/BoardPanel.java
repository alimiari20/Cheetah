package view;

import javax.swing.*;

import model.*;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/** HiDPI-friendly scalable, clickable Ludo board. Painting never changes game state. */
public final class BoardPanel extends JPanel {
    /** The colours around the heroes: blue in Day Mode, like the panels beside the board; gold in Dark Mode; wood at sunset. The 2 vs 2 mode has its own, see gold and deluxe. */
    private static Color around(int day, int dark, int sunset) {
        return new Color(Theme.isSunset() ? sunset : Theme.isDarkMode() ? dark : day);
    }
    /** The flat board of the 2 vs 2 practice: light squares in a dark wooden frame in Day Mode, midnight blue in Dark Mode. */
    private static Color deluxe(int day, int dark) { return new Color(Theme.isDarkMode() ? dark : day); }
    private static Color gold() { return deluxe(0xEDC05A, 0xB98A35); }
    /** The floor of a castle, and the shapes of the heroes that left it, before the team colour is mixed in. */
    private static Color floor() { return deluxe(0xFFFAF0, 0x0B1A3A); }
    private static Color track() { return Theme.isDeluxe() ? deluxe(0xFBF3E2, 0x26406E) : around(0xEAF4FF, 0xFBFCFF, 0xFFF7E2); }
    private GameSession session;
    private CapturePlayback playback;
    private final boolean interactive;
    private List<String> tutorialHighlights = List.of();
    private Piece tutorialActor;
    private List<CaptureAnimation.Point> tutorialRoute = List.of();
    private CaptureAnimation tutorialCapture;
    private Piece tutorialVictim;
    private double tutorialProgress = 1;
    public boolean isCapturePlaying() { return playback != null; }

    boolean playCapture(CaptureMove move, double speed) {
        if (playback != null) throw new IllegalStateException("A capture is already playing");
        playback = new CapturePlayback(new CaptureAnimation(move, session.board(), session::appearance), speed, this::repaint);
        try {
            return playback.play();
        } finally {
            playback = null;
            repaint();
        }
    }

    void cancelCapture() {
        if (playback != null) playback.cancel();
    }

    @Override public void addNotify() {
        super.addNotify();
        if (interactive && !quiet) {
            lifeTimer.start();
            glowTimer.start();
        }
    }

    @Override public void removeNotify() {
        cancelCapture();
        lifeTimer.stop();
        glowTimer.stop();
        cancelHop();
        cheetahTimer.stop();
        super.removeNotify();
    }

    /** The board of the 2 vs 2 match lies in the scenery of its page, which paints it; only the heroes are painted here. */
    private boolean inScenery;
    void lieInScenery() { inScenery=true; }

    /** The rules map shows the board alone and puts its own heroes on it. */
    private boolean withoutHeroes;
    void leaveOutHeroes() { withoutHeroes=true; }

    private boolean quiet;
    void setReducedMotion(boolean quiet) {
        this.quiet=quiet;
        if(quiet){cancelHop();lifeTimer.stop();glowTimer.stop();}
        else if(interactive && isShowing()){lifeTimer.start();glowTimer.start();}
        repaint();
    }
    private boolean reducedMotion(){return quiet || Accessibility.on(Accessibility.Option.REDUCE_MOTION);}

    private float glowPhase = 0f;
    private int lifeTick;                                  // drives the blinking and the bouncing "move me" arrow
    private final javax.swing.Timer lifeTimer = new javax.swing.Timer(150, e -> tickLife());
    private Set<String> opponentSelectionIds = Set.of();
    private String hoverPieceId;                           // movable hero under the mouse: its landing square is shown
    private final javax.swing.Timer glowTimer =
        new javax.swing.Timer(80, e -> {                   // 12 frames a second are enough for a slow pulse
        	if (session != null && !reducedMotion() &&
        	        (!session.legalPieceIds().isEmpty()
        	        || !opponentSelectionIds.isEmpty())) {
                glowPhase += 0.24f;                        // twice the step, so the pulse keeps its speed
                repaintGlow();
            }
        });

    /**
     * Less work for the computer: only the glowing heroes are painted again, not the whole board. Each box
     * holds the hero, its glow and ring, and the bouncing "move me" arrow above it. The landing square under
     * the mouse pulses too, so while a movable hero is hovered the whole board is painted, as before.
     */
    void repaintGlow() {
        if (session == null) return;
        Set<String> glowing = opponentSelectionIds.isEmpty() ? session.legalPieceIds() : opponentSelectionIds;
        if (hoverPieceId != null || hitTargets.isEmpty()) {
            repaint();
            return;
        }
        for (Hit hit : hitTargets) {
            if (!glowing.contains(hit.id())) continue;
            double diameter = Math.max(hit.size(), hit.radius() * 2);   // the drawn hero, or its click area if larger
            if (inScenery) diameter *= 1.7;                    // here the light lies around its feet
            int side = (int) Math.ceil(diameter / 2 + 12);     // the glow reaches 9 px past the hero
            int above = (int) Math.ceil(diameter * 1.3 + 6);   // the arrow bounces above the hero
            repaint((int) Math.floor(hit.x()) - side, (int) Math.floor(hit.y()) - above, 2 * side + 1, above + side + 1);
        }
    }

    /** Idle animation: only the heroes that open or close their eyes are painted again, not the whole board. */
    private void tickLife() {
        if (session == null || !isShowing() || reducedMotion()) return;
        java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(this);
        if (window != null && !window.isActive()) return;  // paused, behind a dialog or in the background
        lifeTick++;
        for (Hit hit : hitTargets) {
            int phase = Math.floorMod(hit.id().hashCode(), 40);
            if ((lifeTick + phase) % 30 == 0 || (lifeTick - 1 + phase) % 30 == 0) {
                int reach = (int) Math.ceil(hit.radius() * 1.4) + 2;
                repaint((int) hit.x() - reach, (int) hit.y() - reach, 2 * reach, 2 * reach);
            }
        }
    }
    private Consumer<String> onSelect = id -> {};
    private Consumer<String> onPreview = id -> {};
    private java.util.function.Function<String,List<String>> movePreview = id -> {
        String target = landingSquare(id);
        return target == null ? List.of() : List.of(target);
    };
    private Consumer<String> onBlockedHover = id -> {};
    private final List<Hit> hitTargets = new ArrayList<>();
    private record Hit(String id, double x, double y, double radius, double size) {   // size: the drawn hero
        boolean contains(double px, double py) { return Math.hypot(px - x, py - y) <= radius; }
    }
    public BoardPanel() {
        this(true);
    }

    BoardPanel(boolean interactive) {
        this.interactive = interactive;
        setOpaque(false);
        setBackground(new Color(21, 49, 116));
        setPreferredSize(new Dimension(710,710));
        ToolTipManager.sharedInstance().registerComponent(this);
        if (!interactive) return;
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (isCapturePlaying()) return;
                String id = pieceAt(e);
                if (id == null || (!opponentSelectionIds.isEmpty() && !opponentSelectionIds.contains(id))) {
                    return;
                }
                if (opponentSelectionIds.isEmpty()) onPreview.accept(selectable(id) ? id : null);
                onSelect.accept(id);
            }

            @Override public void mouseMoved(MouseEvent e) {
                String id = isCapturePlaying() ? null : pieceAt(e);
                boolean legal = id != null && session != null && (opponentSelectionIds.isEmpty()
                        ? session.legalPieceIds().contains(id) : opponentSelectionIds.contains(id));
                setCursor(Cursor.getPredefinedCursor(legal ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                boolean ownMove = opponentSelectionIds.isEmpty();
                showTargetOf(legal && ownMove ? id : null);
                onPreview.accept(legal && ownMove ? id : null);       // only a hero that can move gets a preview
                onBlockedHover.accept(!legal && ownMove ? id : null); // any other hero may get a short reason
            }

            @Override public void mouseExited(MouseEvent e) {
                showTargetOf(null);
                onPreview.accept(null);
                onBlockedHover.accept(null);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }
    private String pieceAt(MouseEvent event) {
        // On a crowded square the click areas can overlap: a piece that can be chosen now wins,
        // then the piece whose centre is nearest to the click (the topmost one on a tie).
        Hit best = null;
        boolean bestSelectable = false;
        double bestDistance = 0;
        for (int i = hitTargets.size() - 1; i >= 0; i--) {
            Hit hit = hitTargets.get(i);
            if (!hit.contains(event.getX(), event.getY())) continue;
            boolean selectable = selectable(hit.id());
            double distance = Math.hypot(event.getX() - hit.x(), event.getY() - hit.y());
            if (best == null || (selectable && !bestSelectable)
                    || (selectable == bestSelectable && distance < bestDistance)) {
                best = hit;
                bestSelectable = selectable;
                bestDistance = distance;
            }
        }
        return best == null ? null : best.id();
    }

    private boolean selectable(String id) {
        return opponentSelectionIds.isEmpty()
                ? session != null && session.legalPieceIds().contains(id)
                : opponentSelectionIds.contains(id);
    }

    /** Where a hero under the mouse can land. A mode with a die of its own (Ludo 13) answers this itself. */
    void setMovePreview(java.util.function.Function<String,List<String>> preview) { movePreview=Objects.requireNonNull(preview); }

    void setOnPreview(Consumer<String> callback) { onPreview=Objects.requireNonNull(callback); }

    void setOnBlockedHover(Consumer<String> callback) { onBlockedHover=Objects.requireNonNull(callback); }

    public void setOnSelect(Consumer<String> callback) { onSelect=Objects.requireNonNull(callback); }

    void setTacticalHighlights(List<String> squares){ tutorialHighlights=List.copyOf(squares); repaint(); }

    void setTutorialMotion(Piece actor, Piece victim, List<String> route, List<String> highlights) {
        tutorialActor = actor;
        tutorialVictim = victim;
        tutorialHighlights = highlights;
        var squares = route.stream().map(Board.Position::parse).toList();
        tutorialRoute = squares.stream()
                .map(p -> new CaptureAnimation.Point(p.column() - .5, p.row() - .5)).toList();
        if (actor != null && actor.state() == Piece.State.CASTLE) {
            var yard = castleArea(session.board(), actor.color(), 0, 0, 1);
            var slot = yardSpot(yard, actor.number());
            tutorialRoute = List.of(new CaptureAnimation.Point(slot[0], slot[1]), tutorialRoute.get(1));
        }
        tutorialCapture = victim == null ? null
                : new CaptureAnimation(new CaptureMove(actor, squares, List.of(victim)), session.board());
        repaint();
    }

    void setTutorialProgress(double progress) {
        if (progress == tutorialProgress) return;
        tutorialProgress = progress;
        repaint();
    }

    private boolean hidesTutorialPiece(Piece piece) {
        return tutorialProgress >= 0 && tutorialProgress < 1 && (piece == tutorialActor || piece == tutorialVictim);
    }

    private void paintTutorial(Graphics2D graphics, double x, double y, double tile) {
        if (tutorialActor == null || tutorialProgress < 0 || tutorialProgress >= 1) return;
        if (tutorialCapture != null) {
            tutorialCapture.paint(graphics, x, y, tile, tutorialProgress);
            return;
        }
        double along = tutorialProgress * (tutorialRoute.size() - 1);
        int step = (int) along;
        double fraction = along - step;
        var point = tutorialRoute.get(step).toward(tutorialRoute.get(step + 1), fraction);
        paintPiece(graphics, tutorialActor, x + point.x() * tile,
                y + (point.y() - Math.sin(Math.PI * fraction) * .45) * tile, tile * .69, false, false);
    }
    // walk animation: when a hero moves forward it walks square by square to its new place (quickly)
    private GameSession watchedSession;
    private final Map<String,Integer> lastPathIndex=new HashMap<>();   // piece id -> path index at the previous update
    private String hopPieceId;                                        // hero that is hopping right now (null = none)
    private List<String> hopSquares=List.of();                        // squares it hops over, start to end
    private long hopStartedAt;
    private long hopLastFrame;                                        // time of the last drawn walk frame (0 = none yet)
    private static final long HOP_MAX_FRAME_GAP=40;                   // longer gaps between frames hold the walk
    private double hopStepMillis;
    private final javax.swing.Timer hopTimer=new javax.swing.Timer(16,e->tickHop());   // 60 frames a second: smooth steps

    void cancelHop() {
        hopTimer.stop();
        hopPieceId = null;
        hopSquares = List.of();
        hopStartedAt = 0;
        hopLastFrame = 0;
        hopStepMillis = 0;
    }

    private void tickHop() {
        if (hopPieceId == null) return;
        // a walk that is never drawn (the board is hidden) still ends, a little later than a drawn one
        double end = hopSquares.size() - 1 + (hopLastFrame == 0 ? 1500 / hopStepMillis : 0);
        if (hopProgress() >= end) cancelHop();
        repaint();
    }

    private double hopProgress() {
        return (System.currentTimeMillis() - hopStartedAt) / hopStepMillis;
    }

    public void setSession(GameSession value) {
        if (session != value) cancelCapture();
        boolean another=value!=watchedSession;
        if(another){cancelHop();watchedSession=value;lastPathIndex.clear();}
        else if(value!=null) startHopIfMoved(value);
        watchCheetah(value,another);
        if(value!=null) for(Player player:value.players()) for(Piece piece:player.pieces()) lastPathIndex.put(piece.id(),piece.pathIndex());
        session=value;
        repaint();
    }
    // Team mode: the cheetah runs over the board after every round. It waits until a walking hero has arrived.
    private CheetahHunt.Run cheetahRun;                               // the run that is shown now, or was shown last
    private double cheetahSteps;                                      // how many squares of it are already shown
    private static final double CHEETAH_STEP=.11;                     // squares in each frame: about 150 ms a square
    private final javax.swing.Timer cheetahTimer=new javax.swing.Timer(16,e->tickCheetah());

    private void watchCheetah(GameSession value,boolean another) {
        CheetahHunt.Run run=value==null || value.cheetah()==null ? null : value.cheetah().lastRun();
        if(run==cheetahRun) return;
        cheetahRun=run;
        cheetahSteps=run==null || another || reducedMotion() ? Double.MAX_VALUE : 0;
        if(cheetahRunning()) cheetahTimer.start(); else cheetahTimer.stop();
    }
    boolean cheetahRunning() { return cheetahRun!=null && cheetahSteps<cheetahRun.route().size()-1; }
    private void tickCheetah() {
        if(hopPieceId==null) cheetahSteps+=CHEETAH_STEP;
        if(!cheetahRunning()) cheetahTimer.stop();
        repaint();
    }
    /** A caught hero stays on its square until the cheetah arrives there. */
    private boolean waitsForCheetah(Piece piece) { return cheetahRunning() && cheetahRun.caught().contains(piece.id()); }
    private boolean sharesItsSquare() {
        for(Player player:session.players()) for(Piece piece:player.pieces())
            if(piece.state()==Piece.State.TRACK && session.cheetah().square().equals(piece.squareId(session.board()))) return true;
        return false;
    }
    /** Where it will go after this round: every square on its way, and a thick frame where it will arrive. */
    private void drawCheetahPlan(Graphics2D d,double x,double y,double s) {
        if(cheetahRunning()) return;
        List<String> plan=session.cheetah().plan();
        for(int i=0;i<plan.size();i++) {
            Board.Position at=Board.Position.parse(plan.get(i));
            boolean last=i==plan.size()-1;
            double inset=s*.1;
            var frame=new RoundRectangle2D.Double(x+(at.column()-1)*s+inset,y+(at.row()-1)*s+inset,s-2*inset,s-2*inset,s*.3,s*.3);
            d.setColor(new Color(242,140,40,70));d.fill(frame);
            d.setColor(CheetahArt.FORECAST);
            d.setStroke(last?new BasicStroke((float)(s*.1)):new BasicStroke((float)(s*.05),BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND,1f,new float[]{(float)(s*.14),(float)(s*.12)},0));
            d.draw(frame);
        }
    }
    private List<CheetahHunt.Danger> dangers=List.of();                // heroes of the player whose turn it is
    void setDangers(List<CheetahHunt.Danger> value) { dangers=List.copyOf(value); repaint(); }
    /** A frame and "Careful!" on every hero in danger: red when the cheetah will arrive there, yellow when it only could. */
    private void drawDangers(Graphics2D d,double x,double y,double s) {
        if(cheetahRunning() || hopPieceId!=null) return;
        for(CheetahHunt.Danger danger:dangers) {
            Piece piece=session.findPiece(danger.pieceId());
            if(piece==null || piece.state()!=Piece.State.TRACK) continue;
            Board.Position at=Board.Position.parse(piece.squareId(session.board()));
            Color fill=danger.target()?new Color(200,24,40):new Color(255,212,59), ink=danger.target()?Color.WHITE:new Color(24,27,47);
            double left=x+(at.column()-1)*s, top=y+(at.row()-1)*s;
            var frame=new RoundRectangle2D.Double(left+s*.05,top+s*.05,s*.9,s*.9,s*.3,s*.3);
            d.setColor(new Color(24,27,47));d.setStroke(new BasicStroke((float)(s*.15)));d.draw(frame);
            d.setColor(fill);d.setStroke(new BasicStroke((float)(s*.09)));d.draw(frame);
            String text=Messages.get("Careful!");
            d.setFont(Theme.font(Math.max(10,(int)Math.round(s*.28)),Font.BOLD));
            FontMetrics m=d.getFontMetrics();
            double width=m.stringWidth(text)+s*.26, height=m.getHeight()+2, board=s*session.board().size();
            double boxX=Math.max(x,Math.min(left+(s-width)/2,x+board-width));
            double boxY=top-height*.75<y ? top+s-height*.25 : top-height*.75;       // above the hero, or below it in the top row
            var box=new RoundRectangle2D.Double(boxX,boxY,width,height,height*.6,height*.6);
            d.setColor(fill);d.fill(box);
            d.setColor(new Color(24,27,47));d.setStroke(new BasicStroke(1.4f));d.draw(box);
            d.setColor(ink);d.drawString(text,(float)(boxX+s*.13),(float)(boxY+1+m.getAscent()));
        }
    }
    private void drawCheetah(Graphics2D d,double x,double y,double s) {
        String from=session.cheetah().square(), to=from;
        double part=0;
        if(cheetahRunning()) {
            int step=(int)cheetahSteps;
            from=cheetahRun.route().get(step);to=cheetahRun.route().get(step+1);part=cheetahSteps-step;
        }
        Board.Position a=Board.Position.parse(from), b=Board.Position.parse(to);
        double column=a.column()+(b.column()-a.column())*part, row=a.row()+(b.row()-a.row())*part;
        double leap=cheetahRunning() ? Math.sin(Math.PI*part)*s*.18 : 0;
        CheetahArt.paint(d,x+(column-.5)*s,y+(row-.5)*s-leap,s*1.45);
    }
    /** Finds a hero that moved forward since the last update and starts its hop animation. */
    private void startHopIfMoved(GameSession value){
        Board board=value.board();
        if (hopPieceId != null) {
            Piece hopping = value.findPiece(hopPieceId);
            if (hopping == null || hopping.pathIndex() < lastPathIndex.get(hopPieceId)) {
                cancelHop();
            }
        }
        for(Player player:value.players()) for(Piece piece:player.pieces()) {
            Integer before=lastPathIndex.get(piece.id());
            int now=piece.pathIndex();
            if(before==null || now<=before) continue;
            List<String> path=piece.route(board);
            List<String> squares=new ArrayList<>();
            if(before<0) { squares.add(board.castleSlot(piece.color(),piece.number())); squares.addAll(path.subList(0,now+1)); }
            else squares.addAll(path.subList(before,now+1));
            if(reducedMotion()) return;   // the hero is drawn at once in its new place
            hopPieceId=piece.id();hopSquares=squares;hopStartedAt=System.currentTimeMillis();
            // the same pace on every square (one clear step each); a long move goes faster, never longer than about 0.65 s
            hopStepMillis=Math.min(120,650.0/(squares.size()-1));
            hopTimer.start();
            return;
        }
    }
    /**
     * The walk starts on its first drawn frame, not when the move was made: the window is still busy for a
     * moment after a move (player cards, LAST MOVES, replay), and that time used to skip the first squares.
     * A pause between two frames (the window busy again) holds the walk instead of jumping ahead.
     */
    private void paceHop(){
        long now=System.currentTimeMillis();
        if(hopLastFrame==0) hopStartedAt=Math.max(hopStartedAt,now);
        else if(now-hopLastFrame>HOP_MAX_FRAME_GAP) hopStartedAt+=now-hopLastFrame-HOP_MAX_FRAME_GAP;
        hopLastFrame=now;
    }
    /** Draws the walking hero between two squares; returns false when the walk has finished. */
    private boolean drawHop(Graphics2D d,double x,double y,double s){
        int steps=hopSquares.size()-1;
        paceHop();
        double progress=hopProgress();
        Piece piece=session.findPiece(hopPieceId);
        if(piece==null || steps<1 || progress>=steps){cancelHop();return false;}
        if(inScenery){drawHopInScenery(d,piece,progress);return true;}
        int k=Math.max(0,(int)progress); double t=Math.max(0,progress-k);
        Board.Position a=Board.Position.parse(hopSquares.get(k)), b=Board.Position.parse(hopSquares.get(k+1));
        double ax=x+(a.column()-.5)*s, ay=y+(a.row()-.5)*s, bx=x+(b.column()-.5)*s, by=y+(b.row()-.5)*s;
        double cx=ax+(bx-ax)*t, cy=ay+(by-ay)*t;                    // walks at an even pace from square to square, no jump
        double grow=fittingGrow(Accessibility.factor(Accessibility.Size.TOKEN_SIZE),s*.69,s,Math.abs(d.getTransform().getScaleX()));
        paintPiece(d,piece,cx,cy,s*.69*grow,false,false,grow);
        return true;
    }
    public void setOpponentSelectionIds(Set<String> ids) {
        opponentSelectionIds = Set.copyOf(ids);
        repaint();
    }
    @Override protected void paintComponent(Graphics g) {
        paintBoard(g);
    }
    private void paintBoard(Graphics g) {
        super.paintComponent(g);
        Graphics2D d=(Graphics2D)g.create();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        hitTargets.clear();
        if(session==null) { d.dispose(); return; }
        Board board=session.board();
        if(inScenery){paintInScenery(d,board);d.dispose();return;}
        int n=board.size();
        double square=Math.min((getWidth()-22.0)/n,(getHeight()-22.0)/n);   // small margin: the board uses almost all its space
        if(square<=0){d.dispose();return;}
        double size=square*n;
        double x=(getWidth()-size)/2;
        double y=(getHeight()-size)/2;
        paintStill(d,board,n,square,size,x,y);
        if (!tutorialHighlights.isEmpty()) {
            d.setStroke(new BasicStroke((float)Math.max(1.5, square * .10)));
            for (String id : tutorialHighlights) {
                var position = Board.Position.parse(id);
                double left = x + (position.column() - .93) * square;
                double top = y + (position.row() - .93) * square;
                var outline = new RoundRectangle2D.Double(left, top, square * .86, square * .86, 6, 6);
                d.setColor(new Color(24, 27, 47, 100));
                d.fill(outline);
                d.setColor(Theme.Tone.PRIMARY.color());
                d.draw(outline);
            }
        }
        if(session.cheetah()!=null) {
            drawCheetahPlan(d,x,y,square);
            boolean behind=!cheetahRunning() && sharesItsSquare();      // heroes safe beside it stay visible
            if(behind) drawCheetah(d,x,y,square);
            drawPieces(d,board,x,y,square);
            if(!behind) drawCheetah(d,x,y,square);
            drawDangers(d,x,y,square);
        } else drawPieces(d,board,x,y,square);
        paintTutorial(d,x,y,square);
        if (playback != null) playback.animation.paint(d, x, y, square, playback.progress());
        d.setColor(new Color(66,87,114));
        d.setStroke(new BasicStroke(2f));
        d.draw(new RoundRectangle2D.Double(x-1,y-1,size+2,size+2,6,6));
        d.dispose();
    }

    // ---- The match in the scenery: the board is part of the picture behind this panel (see SunsetScene). ----

    /** A hero and the place of its feet, in squares from the top-left corner of the board. */
    private record Stand(Piece piece,double column,double row,double diameter,double reach) {}
    private static final double FEET=.34;                          // the feet are below the middle of the square
    private static final Color LIGHT=new Color(0xFFE27A), LIGHT_EDGE=new Color(0xFFF2B8), AIM=new Color(0xFF2D41);

    private void paintInScenery(Graphics2D d,Board board) {
        SunsetBoard place=SunsetBoard.fit(getWidth(),getHeight());
        paintTeamAreas(d,board,place);
        boolean hopping=hopPieceId!=null;
        if(hopping && playback!=null && playback.animation.hides(session.findPiece(hopPieceId))) {cancelHop();hopping=false;}
        for(String square:tutorialHighlights) paintSquareLight(d,place,square,1);
        for(String square:hoverSquares()) paintSquareLight(d,place,square,.55+.45*pulse());
        List<Stand> stands=stands(board,place,hopping);
        stands.sort(Comparator.comparingDouble(Stand::row));       // the nearer hero stands in front
        for(Stand stand:stands) if(selectable(stand.piece().id())) paintGroundLight(d,place,stand);
        for(Stand stand:stands) {
            Point2D feet=place.at(stand.column(),stand.row());
            paintLongShadow(d,stand.piece().number(),feet,stand.diameter());
        }
        for(Stand stand:stands) {
            Point2D feet=place.at(stand.column(),stand.row());
            double tall=tall(stand.piece().number(),stand.diameter()), cy=feet.getY()-tall*.45;
            drawHero(d,stand.piece(),feet.getX(),cy,stand.diameter(),1);
            if(Accessibility.symbols()) PlayerSymbols.badge(d,stand.piece().color(),feet.getX()+stand.diameter()*.42,feet.getY()-tall*.1,
                    Math.max(stand.diameter()*.42,12)*Math.min(Accessibility.factor(Accessibility.Size.SYMBOL_SIZE),1.6));
            hitTargets.add(new Hit(stand.piece().id(),feet.getX(),cy,stand.reach(),stand.diameter()));
            if(selectable(stand.piece().id()) && opponentSelectionIds.isEmpty()) paintMoveMe(d,feet.getX(),feet.getY()-tall-stand.diameter()*.2,stand.diameter());
        }
        if(hopping && !drawHop(d,0,0,1)) repaint();
        if(playback!=null) playback.animation.paint(d,point -> {
            double unit=place.unit(point.y());
            Point2D at=place.at(point.x(),point.y());
            return new AffineTransform(unit,0,0,unit,at.getX()-point.x()*unit,at.getY()-(point.y()+.16)*unit);
        },1.12,playback.progress());
    }

    private List<Stand> stands(Board board,SunsetBoard place,boolean hopping) {
        List<Stand> stands=new ArrayList<>();
        Map<String,List<Piece>> squares=new LinkedHashMap<>();
        PlayerColor[] goal=goalColors(board.difficulty());
        double[][] side={{0,-1},{1,0},{0,1},{-1,0}};
        double larger=Accessibility.factor(Accessibility.Size.TOKEN_SIZE), middle=board.size()/2.0;
        for(Player player:session.players()) {
            double[] yard=castleArea(board,player.color(),0,0,1);
            int k=Arrays.asList(goal).indexOf(player.color()), home=0;
            for(Piece piece:player.pieces()) {
                boolean shown=!(hopping && piece.id().equals(hopPieceId)) && (playback==null || !playback.animation.hides(piece));
                if(piece.state()==Piece.State.FINISHED) {
                    double[] spot=HOME_SPOTS[home++];
                    double column=middle+side[k][0]*spot[0]-side[k][1]*spot[1], row=middle+side[k][1]*spot[0]+side[k][0]*spot[1];
                    if(shown) stands.add(stand(place,piece,column,row+.2,.62));
                } else if(!shown) continue;
                else if(piece.state()==Piece.State.CASTLE) {
                    double column=yard[0]+yard[2]/2+(leftInCastle(piece.number())?-1.25:1.25), row=yard[1]+yard[3]/2+(piece.number()<2?-1.25:1.25)+.42;
                    // whole pixels, and never so tall that the back row disappears behind the front row
                    double unit=place.unit(middle), whole=Math.floor(2.6*unit/BIG_ROWS);
                    double diameter=whole<1?unit*1.25:Math.min(unit*1.7,(whole+.95)*38/1.3/MAX_GROWTH);
                    stands.add(new Stand(piece,column,row,diameter,diameter*.55));
                } else squares.computeIfAbsent(piece.squareId(board),id->new ArrayList<>()).add(piece);
            }
        }
        for(Map.Entry<String,List<Piece>> entry:squares.entrySet()) {
            Board.Position at=Board.Position.parse(entry.getKey());
            List<Piece> together=entry.getValue();
            int count=together.size();
            for(int i=0;i<count;i++) {
                if(count==1) {stands.add(stand(place,together.get(i),at.column()-.5,at.row()-.5+FEET,1.16*Math.min(larger,1.25)));continue;}
                double[] spot=count==2?new double[]{i==0?-.22:.22,0}:new double[]{i%2==0?-.22:.22,i/2%2==0?-.2:.12};
                double unit=place.unit(middle);
                stands.add(new Stand(together.get(i),at.column()-.5+spot[0],at.row()-.5+FEET+spot[1],unit*(count==2?.8:.62),Math.max(unit*.24,7)));
            }
        }
        return stands;
    }
    private static Stand stand(SunsetBoard place,Piece piece,double column,double row,double size) {
        double diameter=place.unit(7.5)*size;                         // the same in every row: a hero does not grow while it walks
        return new Stand(piece,column,row,diameter,Math.max(diameter*.5,9));
    }
    /** The height of a hero on the screen. */
    private static double tall(int number,double diameter) {
        HeroScale size=heroScale(diameter*1.3/38);
        return (size.compact()?COMPACT_HEROES:HEROES)[number].length*size.pixel();
    }

    private void drawHopInScenery(Graphics2D d,Piece piece,double progress) {
        SunsetBoard place=SunsetBoard.fit(getWidth(),getHeight());
        int step=Math.max(0,(int)progress);
        double part=Math.max(0,progress-step);
        Board.Position a=Board.Position.parse(hopSquares.get(step)), b=Board.Position.parse(hopSquares.get(step+1));
        double column=a.column()+(b.column()-a.column())*part-.5, row=a.row()+(b.row()-a.row())*part-.5+FEET;
        Point2D feet=place.at(column,row);
        double diameter=place.unit(7.5)*1.16*Math.min(Accessibility.factor(Accessibility.Size.TOKEN_SIZE),1.25);
        paintLongShadow(d,piece.number(),feet,diameter);
        drawHero(d,piece,feet.getX(),feet.getY()-tall(piece.number(),diameter)*.45,diameter,1);
    }

    private void paintSquareLight(Graphics2D d,SunsetBoard place,String square,double strength) {
        Board.Position at=Board.Position.parse(square);
        Shape area=place.area(at.column()-.95,at.row()-.95,at.column()-.05,at.row()-.05);
        d.setColor(new Color(255,210,70,(int)(150*strength)));d.fill(area);
        d.setColor(new Color(0x7A3A00));d.setStroke(new BasicStroke(4.5f));d.draw(area);
        d.setColor(LIGHT);d.setStroke(new BasicStroke(2.2f));d.draw(area);
    }
    /** A pool of light on the ground under a hero that can be chosen; red when it is an opponent's hero. */
    private void paintGroundLight(Graphics2D d,SunsetBoard place,Stand stand) {
        boolean opponent=!opponentSelectionIds.isEmpty(), castle=stand.piece().state()==Piece.State.CASTLE;
        Point2D middle=place.at(stand.column(),stand.row()-(castle?.30:.18));
        double r=castle?place.unit(stand.row())*1.02:Math.min(stand.diameter()*.5,place.unit(stand.row())*.56), wide=.05+.04*pulse();
        Color light=opponent?AIM:LIGHT;
        for(int i=5;i>0;i--) {
            double glow=r*(1+i*wide);
            d.setColor(SunsetScene.faint(light,40));
            d.fill(new Ellipse2D.Double(middle.getX()-glow,middle.getY()-glow*.88,2*glow,1.76*glow));
        }
        Shape ring=new Ellipse2D.Double(middle.getX()-r,middle.getY()-r*.88,2*r,1.76*r);
        d.setColor(new Color(0x7A3A00));d.setStroke(new BasicStroke(4.5f));d.draw(ring);
        d.setColor(opponent?AIM:LIGHT_EDGE);d.setStroke(new BasicStroke(2.6f));d.draw(ring);
    }
    private void paintMoveMe(Graphics2D d,double x,double y,double diameter) {
        double a=Math.max(6,diameter*.13), top=y-(reducedMotion()?0:Math.abs(Math.sin(lifeTick*.5))*a*.6);
        Path2D arrow=new Path2D.Double();
        arrow.moveTo(x-a,top);arrow.lineTo(x+a,top);arrow.lineTo(x,top+a*1.1);arrow.closePath();
        d.setColor(new Color(0xFFD25A));d.fill(arrow);
        d.setColor(new Color(0x2A0E12));d.setStroke(new BasicStroke(1.8f));d.draw(arrow);
    }

    /** The picture has the usual team colours: with a colour profile, patterns or symbols the team areas are painted over it. */
    private void paintTeamAreas(Graphics2D d,Board board,SunsetBoard place) {
        boolean recolour=Accessibility.profile()!=Accessibility.Profile.DEFAULT, patterns=Accessibility.on(Accessibility.Option.PATTERNS);
        int n=board.size(), centre=n/2+1;
        double middle=n/2.0, symbol=.42*Math.min(Accessibility.factor(Accessibility.Size.SYMBOL_SIZE),1.9);
        if(recolour || patterns) {
            for(int row=1;row<=n;row++) for(int col=1;col<=n;col++) {
                Board.Cell cell=board.cell(row,col);
                PlayerColor team=parseColor(cell.color());
                boolean path="homePath".equals(cell.type()), start="start".equals(cell.symbol());
                if(team!=null && (path || start)) paintTeamArea(d,team,place.area(col-.95,row-.95,col-.05,row-.05),place.unit(row),recolour,patterns && path);
                if(start && recolour) paintLegendIcon(d,"start",place.at(col-.5,row-.5).getX(),place.at(col-.5,row-.5).getY(),place.unit(row));
            }
            for(PlayerColor team:PlayerColor.values()) {
                double[] yard=castleArea(board,team,0,0,1);
                Area frame=new Area(place.area(yard[0]+.06,yard[1]+.06,yard[0]+yard[2]-.06,yard[1]+yard[3]-.06));
                frame.subtract(new Area(place.area(yard[0]+.38,yard[1]+.38,yard[0]+yard[2]-.38,yard[1]+yard[3]-.38)));
                paintTeamArea(d,team,frame,place.unit(yard[1]+3),recolour,patterns);
                if(!recolour) continue;
                d.setColor(SunsetScene.faint(Theme.blend(Theme.player(team),Color.WHITE,.80f),225));
                d.fill(place.area(yard[0]+.40,yard[1]+.40,yard[0]+yard[2]-.40,yard[1]+yard[3]-.40));
            }
            PlayerColor[] goal=goalColors(board.difficulty());
            double[][] corner={{-1,-1},{1,-1},{1,1},{-1,1}};
            for(int i=0;i<4;i++) {
                Path2D triangle=new Path2D.Double();
                Point2D tip=place.at(middle,middle), a=place.at(middle+1.4*corner[i][0],middle+1.4*corner[i][1]), b=place.at(middle+1.4*corner[(i+1)%4][0],middle+1.4*corner[(i+1)%4][1]);
                triangle.moveTo(tip.getX(),tip.getY());triangle.lineTo(a.getX(),a.getY());triangle.lineTo(b.getX(),b.getY());triangle.closePath();
                Area area=new Area(triangle);
                double r=place.unit(middle)*.66;
                area.subtract(new Area(new Ellipse2D.Double(tip.getX()-r,tip.getY()-r,2*r,2*r)));
                paintTeamArea(d,goal[i],area,place.unit(middle),recolour,patterns);
            }
        }
        if(!Accessibility.symbols()) return;
        for(int row=1;row<=n;row++) for(int col=1;col<=n;col++) {
            if(Math.abs(row-centre)<=1 && Math.abs(col-centre)<=1) continue;
            Board.Cell cell=board.cell(row,col);
            PlayerColor team="homePath".equals(cell.type()) && "-".equals(cell.symbol())?parseColor(cell.color()):null;
            Point2D at=place.at(col-.5,row-.5);
            if(team!=null) PlayerSymbols.paint(d,team,at.getX(),at.getY(),place.unit(row)*symbol);
        }
        for(PlayerColor team:PlayerColor.values()) {
            double[] yard=castleArea(board,team,0,0,1);
            Point2D at=place.at(yard[0]+yard[2]/2,yard[1]+yard[3]/2);
            PlayerSymbols.paint(d,team,at.getX(),at.getY(),place.unit(yard[1])*symbol*1.3);
        }
    }
    private static void paintTeamArea(Graphics2D d,PlayerColor team,Shape area,double unit,boolean recolour,boolean pattern) {
        if(recolour) {d.setColor(Theme.player(team));d.fill(area);}
        if(pattern) PlayerSymbols.pattern(d,team,area,unit,Theme.player(team));
    }

    /** The shadows of the heroes by number and size: the low sun throws them to the front and to the right. */
    private final Map<List<Object>,java.awt.image.BufferedImage> longShadows=new HashMap<>();
    private void paintLongShadow(Graphics2D d,int number,Point2D feet,double diameter) {
        int side=(int)Math.ceil(diameter*3.4);
        if(longShadows.size()>80) longShadows.clear();                 // the window was resized many times
        java.awt.image.BufferedImage shape=longShadows.computeIfAbsent(List.of(number,side),key->shadowShape(number,side,diameter));
        Graphics2D g=(Graphics2D)d.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setComposite(AlphaComposite.SrcOver.derive(.24f));
        double foot=side/2.0+tall(number,diameter)*.45;
        for(int i=0;i<2;i++) {
            AffineTransform lying=new AffineTransform(1,0,-.62-i*.04,-.34-i*.03,feet.getX(),feet.getY()-2);
            lying.translate(-side/2.0,-foot);
            g.drawImage(shape,lying,null);
        }
        g.dispose();
    }
    private static java.awt.image.BufferedImage shadowShape(int number,int side,double diameter) {
        var shape=new java.awt.image.BufferedImage(side,side,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=shape.createGraphics();
        paintHero(g,number,Color.GRAY,side/2.0,side/2.0,diameter,false);
        g.setComposite(AlphaComposite.SrcIn);
        g.setColor(new Color(24,6,22));
        g.fillRect(0,0,side,side);
        g.dispose();
        return shape;
    }

    // The squares, castles, HOME and icons stay the same between frames, so they are painted once
    // into an image. Animation frames copy that image and draw only the heroes on top.
    private java.awt.image.BufferedImage stillImage;
    private List<Object> stillKey;

    private void paintStill(Graphics2D d,Board board,int n,double square,double size,double x,double y) {
        AffineTransform at=d.getTransform();
        double scale=at.getScaleX();                                   // 1 on a normal screen, more on HiDPI
        int w=(int)Math.ceil(getWidth()*scale)+1, h=(int)Math.ceil(getHeight()*scale)+1;
        int left=(int)Math.floor(at.getTranslateX()), top=(int)Math.floor(at.getTranslateY());
        boolean plain=scale>0 && scale==at.getScaleY() && at.getShearX()==0 && at.getShearY()==0;
        if(!plain || w<=0 || h<=0 || (long)w*h>16_000_000L) {          // unusual target: paint directly
            drawStill(d,board,n,square,size,x,y);
            return;
        }
        int cells=0;
        for(int row=1;row<=n;row++)for(int col=1;col<=n;col++) cells=31*cells+board.cell(row,col).hashCode();
        List<Object> key=List.of(w,h,scale,at.getTranslateX()-left,at.getTranslateY()-top,
                board.difficulty(),cells,Theme.isDarkMode(),Theme.isSunset(),Theme.isDeluxe(),Messages.isHebrew(),Accessibility.key());
        if(!key.equals(stillKey)) {
            stillImage=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            stillKey=key;
            Graphics2D still=stillImage.createGraphics();
            still.setRenderingHints(d.getRenderingHints());
            still.translate(-left,-top);
            still.transform(at);                                       // same pixel grid as painting on the screen
            drawStill(still,board,n,square,size,x,y);
            still.dispose();
        }
        Graphics2D pixels=(Graphics2D)d.create();
        pixels.setTransform(new AffineTransform());
        pixels.drawImage(stillImage,left,top,null);
        pixels.dispose();
        d.setStroke(new BasicStroke(1.5f));                            // same pen and font drawStill leaves behind
        d.setFont(Theme.font(Math.max(10f,(float)(square*.37)),Font.BOLD));
    }

    private void drawStill(Graphics2D d,Board board,int n,double square,double size,double x,double y) {
        d.setColor(new Color(0,0,0,50));
        d.fill(new RoundRectangle2D.Double(x-6,y-2,size+18,size+19,16,16));
        d.setColor(Theme.isDeluxe() ? gold() : around(0x2560AE,0xFFB80B,0x8A4B20));
        d.fill(new RoundRectangle2D.Double(x-9,y-9,size+18,size+18,14,14));
        d.setColor(Theme.isDeluxe() ? deluxe(0x2A1410,0x01040E) : around(0x0B2450,0x1A2C5B,0x3A1A0C));
        d.fill(new RoundRectangle2D.Double(x-4,y-4,size+8,size+8,7,7));
        d.setColor(Color.WHITE);
        d.fill(new RoundRectangle2D.Double(x,y,size,size,3,3));
        boolean night=Theme.isDeluxe() && Theme.isDarkMode();              // dark squares need a softer light edge
        for(int row=1;row<=n;row++)for(int col=1;col<=n;col++) {
            Board.Cell cell=board.cell(row,col);
            double xx=x+(col-1)*square, yy=y+(row-1)*square;
            Color fill=cellFill(cell);
            double bevel=Math.max(1,Math.round(square*.1));
            d.setColor(fill); d.fill(new Rectangle2D.Double(xx,yy,square,square));
            d.setColor(Theme.blend(fill,Color.WHITE,night?.20f:.65f));                     // pixel bevel: light top-left
            d.fill(new Rectangle2D.Double(xx,yy,square,bevel)); d.fill(new Rectangle2D.Double(xx,yy,bevel,square));
            d.setColor(Theme.blend(fill,new Color(20,30,70),night?.35f:.08f));             // soft shade bottom-right
            d.fill(new Rectangle2D.Double(xx,yy+square-bevel,square,bevel)); d.fill(new Rectangle2D.Double(xx+square-bevel,yy,bevel,square));
            if(Accessibility.on(Accessibility.Option.PATTERNS) && "homePath".equals(cell.type())) {
                PlayerColor team=parseColor(cell.color());
                if(team!=null) PlayerSymbols.pattern(d,team,new Rectangle2D.Double(xx,yy,square,square),square,fill);
            }
            d.setColor(night ? new Color(0x0A1838) : around(0x86A9D6,0x7886AA,0xD2B283));
            d.setStroke(new BasicStroke(.8f));
            d.draw(new Rectangle2D.Double(xx,yy,square,square));
        }
        drawCastles(d,board,x,y,square);
        drawGoal(d,board,x,y,square);
        double icon=Math.min(Accessibility.factor(Accessibility.Size.SYMBOL_SIZE),1.3);   // icons stay inside their square
        for(int row=1;row<=n;row++)for(int col=1;col<=n;col++) {
            Board.Cell cell=board.cell(row,col);
            if("-".equals(cell.symbol())) continue;
            drawSymbol(d,cell,x+(col-.5)*square,y+(row-.5)*square,square*icon);
        }
        if(Accessibility.symbols()) drawPathSymbols(d,board,x,y,square);
    }

    private Color cellFill(Board.Cell c) {
        if (Theme.isDeluxe()) {
            PlayerColor team = "homePath".equals(c.type()) || "start".equals(c.symbol()) ? parseColor(c.color()) : null;
            return team == null ? track() : Theme.blend(Theme.player(team), track(), Theme.isDarkMode() ? .38f : .42f);
        }
        if ("homeCenter".equals(c.type())) return new Color(246,247,251);
        if ("castle".equals(c.type())) return new Color(251,252,255);
        if ("homePath".equals(c.type())) {
            PlayerColor color=parseColor(c.color());
            if(color!=null)return Theme.blend(Theme.player(color),Color.WHITE,.45f);
        }
        if ("start".equals(c.symbol())) {
            PlayerColor color = parseColor(c.color());
            if (color!=null) return Theme.blend(Theme.player(color),Color.WHITE,.27f);
        }
        return track();
    }
    private static PlayerColor parseColor(String value) {
        try { return PlayerColor.valueOf(value.toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException ex) { return null; }
    }




private void drawCastles(Graphics2D d, Board board,
                         double ox, double oy, double s) {

    if (board.difficulty() == Difficulty.EASY ||
        board.difficulty() == Difficulty.MEDIUM ||
        board.difficulty() == Difficulty.HARD) {

        PlayerColor[] colors;
        int[][] corners;

        if (board.difficulty() == Difficulty.EASY) {

            // Easy - unchanged
            colors = new PlayerColor[] {
                PlayerColor.GREEN, PlayerColor.YELLOW,
                PlayerColor.RED, PlayerColor.BLUE
            };

            corners = new int[][] {
                {0, 0}, {0, 9}, {9, 0}, {9, 9}
            };

        } else if (board.difficulty() == Difficulty.MEDIUM) {

            // Medium - unchanged
            colors = new PlayerColor[] {
                PlayerColor.RED, PlayerColor.GREEN,
                PlayerColor.BLUE, PlayerColor.YELLOW
            };

            corners = new int[][] {
                {1, 1}, {1, 10}, {10, 1}, {10, 10}
            };

        } else {

            // Hard - new
            colors = new PlayerColor[] {
                PlayerColor.RED, PlayerColor.GREEN,
                PlayerColor.BLUE, PlayerColor.YELLOW
            };

            corners = new int[][] {
                {2, 2}, {2, 11},
                {11, 2}, {11, 11}
            };
        }

        for (int i = 0; i < colors.length; i++) {

            Color color = Theme.player(colors[i]);

            double x = ox + corners[i][1] * s;
            double y = oy + corners[i][0] * s;

            // Outer castle: 6x6
            d.setColor(color);
            d.fill(new Rectangle2D.Double(
                x, y, 6 * s, 6 * s
            ));
            if (Accessibility.on(Accessibility.Option.PATTERNS))      // accessibility: the team pattern on the frame
                PlayerSymbols.pattern(d, colors[i], new Rectangle2D.Double(x, y, 6 * s, 6 * s), s, color);

            // White inner castle
            double margin = CASTLE_MARGIN * s;

            d.setColor(Theme.isDeluxe() && Theme.isDarkMode() ? gold() : Color.WHITE);
            d.fill(new RoundRectangle2D.Double(
                x + margin, y + margin,
                6 * s - 2 * margin,
                6 * s - 2 * margin,
                s * 0.25, s * 0.25
            ));
        }

        return;
    }

    // Original fallback rendering - unchanged
    for (PlayerColor color : PlayerColor.values()) {

        int minR = Integer.MAX_VALUE, minC = Integer.MAX_VALUE;
        int maxR = 0, maxC = 0;

        for (int i = 0; i < 4; i++) {

            Board.Position spot =
                Board.Position.parse(board.castleSlot(color, i));

            minR = Math.min(minR, spot.row());
            minC = Math.min(minC, spot.column());
            maxR = Math.max(maxR, spot.row());
            maxC = Math.max(maxC, spot.column());
        }

        double bx = ox + (minC - 1.45) * s;
        double by = oy + (minR - 1.45) * s;
        double width = (maxC - minC + 1.9) * s;
        double height = (maxR - minR + 1.9) * s;

        d.setColor(Theme.blend(
            Theme.player(color), Color.WHITE, .86f));

        d.fill(new RoundRectangle2D.Double(
            bx, by, width, height, s * .65, s * .65));

        d.setColor(Theme.blend(
            Theme.player(color), Color.WHITE, .15f));

        d.setStroke(new BasicStroke(
            Math.max(2.7f, (float)(s * .115))));

        d.draw(new RoundRectangle2D.Double(
            bx, by, width, height, s * .65, s * .65));
    }
}




    private void drawGoal(Graphics2D d,Board board,double x,double y,double s) {
        int mid=board.size()/2;
        double cx=x+(mid+.5)*s,cy=y+(mid+.5)*s, r=s*1.48;
        Polygon north=new Polygon(new int[]{(int)(cx-r),(int)(cx+r),(int)cx},
                                  new int[]{(int)(cy-r),(int)(cy-r),(int)cy},3);
        Polygon east=new Polygon(new int[]{(int)(cx+r),(int)(cx+r),(int)cx},
                                 new int[]{(int)(cy-r),(int)(cy+r),(int)cy},3);
        Polygon south=new Polygon(new int[]{(int)(cx-r),(int)(cx+r),(int)cx},
                                  new int[]{(int)(cy+r),(int)(cy+r),(int)cy},3);
        Polygon west=new Polygon(new int[]{(int)(cx-r),(int)(cx-r),(int)cx},
                                 new int[]{(int)(cy-r),(int)(cy+r),(int)cy},3);
        Polygon[] quadrants={north,east,south,west};
        PlayerColor[] colors=goalColors(board.difficulty());
        for(int i=0;i<4;i++) {
            d.setColor(Theme.player(colors[i]));d.fill(quadrants[i]);
            if(Accessibility.on(Accessibility.Option.PATTERNS)) PlayerSymbols.pattern(d,colors[i],quadrants[i],s,Theme.player(colors[i]));
        }
        d.setStroke(new BasicStroke(1.5f));
        d.setColor(new Color(96,109,134));
        for(Polygon triangle:quadrants) d.draw(triangle);      // the four colours say it is home; no word on top
    }
    /**
     * Accessibility: the player symbol on every square of a home path and in each HOME triangle,
     * so the paths can be told apart without their colours.
     */
    private void drawPathSymbols(Graphics2D d,Board board,double x,double y,double s) {
        double k=Math.min(Accessibility.factor(Accessibility.Size.SYMBOL_SIZE),1.9);   // .42 x 1.9: still inside the square
        int centre=board.size()/2+1;
        for(int row=1;row<=board.size();row++)for(int col=1;col<=board.size();col++) {
            if(Math.abs(row-centre)<=1 && Math.abs(col-centre)<=1) continue;   // under the HOME triangles: one symbol there
            Board.Cell cell=board.cell(row,col);
            if(!"homePath".equals(cell.type()) || !"-".equals(cell.symbol())) continue;
            PlayerColor color=parseColor(cell.color());
            if(color!=null) PlayerSymbols.paint(d,color,x+(col-.5)*s,y+(row-.5)*s,s*.42*k);
        }
        int mid=board.size()/2;
        double cx=x+(mid+.5)*s,cy=y+(mid+.5)*s,out=s*1.3;
        double[][] side={{0,-1},{1,0},{0,1},{-1,0}};                  // top, right, bottom, left
        PlayerColor[] goal=goalColors(board.difficulty());
        for(int i=0;i<4;i++) PlayerSymbols.paint(d,goal[i],cx+side[i][0]*out,cy+side[i][1]*out,s*.34*Math.min(k,1.6),Color.WHITE);
    }
    /** Accessibility: the player symbol in the corner of its castle. */
    private static void drawCastleSymbol(Graphics2D d,double[] yard,double s,PlayerColor color) {
        double size=s*.6*Accessibility.factor(Accessibility.Size.SYMBOL_SIZE), margin=CASTLE_MARGIN*s+size*.62;
        PlayerSymbols.paint(d,color,yard[0]+margin,yard[1]+margin,size);
    }
    /** Colour of each HOME triangle, in the order top, right, bottom, left. */
    private static PlayerColor[] goalColors(Difficulty difficulty) {
        return difficulty==Difficulty.EASY
            ? new PlayerColor[]{PlayerColor.YELLOW,PlayerColor.BLUE,PlayerColor.RED,PlayerColor.GREEN}
            : new PlayerColor[]{PlayerColor.GREEN,PlayerColor.YELLOW,PlayerColor.BLUE,PlayerColor.RED};
    }

    /*
     * Board icons drawn as pixel art, in the same style as the hero pieces.
     * Letters: O outline, Y gold, H gold highlight, C icon colour, L white, G gift, P ribbon, X filled (outline added automatically).
     */
    private static final String[] STAR_ART={".....O.....","....OHO....","....OYO....","OOOOYYYOOOO","OHYYYYYYYYO",".OYYYYYYYO.",
        "..OYYYYYO..","..OYYOYYO..",".OYYO.OYYO.",".OYO...OYO.",".OO.....OO."};
    private static final String[] QUESTION_ART={"...OOOOO...","..OCCCCCO..",".OCCLLLCCO.","OCCLLCLLCCO","OCCCCCLLCCO","OCCCCLLCCCO",
        "OCCCCLLCCCO","OCCCCCCCCCO",".OCCCLLCCO.","..OCCCCCO..","...OOOOO..."};
    private static final String[] GIFT_ART={"..OO...OO..",".OPPO.OPPO.","..OOPOPOO..","OOOOOOOOOOO","OGGGGPGGGGO","OOOOOOOOOOO",
        ".OGGGPGGGO.",".OGGGPGGGO.",".OGGGPGGGO.",".OGGGPGGGO.",".OOOOOOOOO."};
    private static final String[] HASH_ART={".X.X.","XXXXX",".X.X.","XXXXX",".X.X."};
    private static final String[] ARROW_ART={"....X...","....XX..","XXXXXXX.","XXXXXXXX","XXXXXXX.","....XX..","....X..."};   // points right
    /** Draws one board icon ("star", "question", "surprise", "start" or "arrow") outside the board, e.g. in a legend. */
    static void paintLegendIcon(Graphics2D d,String symbol,double cx,double cy,double s) {
        Map<Character,Color> colors=new HashMap<>();
        colors.put('O',new Color(14,18,40)); colors.put('L',Color.WHITE);
        colors.put('Y',new Color(244,174,45)); colors.put('H',new Color(255,230,140));
        colors.put('C',new Color(221,72,99)); colors.put('G',new Color(147,89,211)); colors.put('P',new Color(255,205,60));
        colors.put('X',new Color(77,88,104));
        Object aa=d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        switch(symbol) {
            case "star" -> drawPixelIcon(d,STAR_ART,colors,cx,cy,s*.8/13,0,false);
            case "question" -> drawPixelIcon(d,QUESTION_ART,colors,cx,cy,s*.8/13,0,false);
            case "surprise" -> drawPixelIcon(d,GIFT_ART,colors,cx,cy,s*.8/13,0,false);
            case "start" -> drawPixelIcon(d,HASH_ART,colors,cx,cy,s*.62/7,0,false);
            case "arrow" -> { colors.put('X',new Color(173,202,250)); drawPixelIcon(d,ARROW_ART,colors,cx,cy,s*.72/10,0,true); }
            default -> {}
        }
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,aa);
    }
    private void drawSymbol(Graphics2D d,Board.Cell cell,double cx,double cy,double s) {
        Color ink=new Color(14,18,40);
        Map<Character,Color> colors=new HashMap<>();
        colors.put('O',ink); colors.put('L',Color.WHITE);
        colors.put('Y',new Color(244,174,45)); colors.put('H',new Color(255,230,140));
        Object aa=d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        double u=s*.8/13;
        switch(cell.symbol()) {
            case "star" -> drawPixelIcon(d,STAR_ART,colors,cx,cy,u,0,false);
            case "question" -> {
                colors.put('C',switch (cell.specialColor()) {
                    case "yellow" -> new Color(218,151,16);
                    case "green" -> new Color(20,143,109);
                    default -> new Color(221,72,99);
                });
                drawPixelIcon(d,QUESTION_ART,colors,cx,cy,u,0,false);
            }
            case "surprise" -> {
                colors.put('G',new Color(147,89,211)); colors.put('P',new Color(255,205,60));
                drawPixelIcon(d,GIFT_ART,colors,cx,cy,u,0,false);
            }
            case "start" -> {
                colors.put('X',!Theme.isDeluxe()?new Color(77,88,104):Theme.isDarkMode()?new Color(0xF4F1FA):ink);
                drawPixelIcon(d,HASH_ART,colors,cx,cy,s*.62/7,0,false);
            }
            case "arrow" -> {
                PlayerColor color=parseColor(cell.specialColor());
                colors.put('X',color==null?new Color(173, 202, 250):Theme.player(color));
                int turns=switch(cell.arrow()) { case "down" -> 1; case "left" -> 2; case "up" -> 3; default -> 0; };
                drawPixelIcon(d,ARROW_ART,colors,cx,cy,s*.72/10,turns,true);
            }
            default -> {}
        }
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,aa);
    }
    /** Paints square pixel art centred on (cx,cy), rotated by quarter turns; optionally adds a dark outline around X pixels. */
    private static void drawPixelIcon(Graphics2D d,String[] art,Map<Character,Color> colors,double cx,double cy,double u,int turns,boolean outline) {
        int h=art.length, w=art[0].length(), size=Math.max(w,h);
        char[][] grid=new char[size+2][size+2];
        for(char[] row:grid) Arrays.fill(row,'.');
        for(int r=0;r<h;r++) for(int c=0;c<w;c++) {
            int rr=r+(size-h)/2, cc=c+(size-w)/2;
            for(int t=0;t<turns;t++) { int tmp=rr; rr=cc; cc=size-1-tmp; }     // quarter turn clockwise
            grid[rr+1][cc+1]=art[r].charAt(c);
        }
        if(outline) for(int r=0;r<size+2;r++) for(int c=0;c<size+2;c++) {
            if(grid[r][c]!='.') continue;
            for(int dr=-1;dr<=1;dr++) for(int dc=-1;dc<=1;dc++) {
                int nr=r+dr, nc=c+dc;
                if(Math.abs(dr)+Math.abs(dc)==1&&nr>=0&&nc>=0&&nr<size+2&&nc<size+2&&grid[nr][nc]=='X') grid[r][c]='O';
            }
        }
        double ox=cx-(size+2)*u/2, oy=cy-(size+2)*u/2;
        for(int r=0;r<size+2;r++) for(int c=0;c<size+2;c++) {
            Color color=colors.get(grid[r][c]);
            if(color==null) continue;
            d.setColor(color);
            d.fill(new Rectangle2D.Double(Math.floor(ox+c*u),Math.floor(oy+r*u),Math.ceil(u)+.5,Math.ceil(u)+.5));
        }
    }

    private void drawPieces(Graphics2D d,Board board,double x,double y,double s) {
        Map<String,List<Piece>> grouped=new LinkedHashMap<>();
        // colours that are not playing in this game: a faded stone castle instead of an empty white yard
        for(PlayerColor color:PlayerColor.values()) {
            boolean playing=false;
            for(Player player:session.players()) if(player.color()==color) playing=true;
            if(playing) continue;
            double[] yard=castleArea(board,color,x,y,s);
            if(yard!=null) drawClosedCastle(d,color,yard,s);
        }
        boolean hopping=hopPieceId!=null;
        if(hopping && playback!=null && playback.animation.hides(session.findPiece(hopPieceId))) {
            cancelHop();hopping=false;                            // a capture is playing: its animation moves this hero
        }
        for(Player player:session.players()) {
            double[] yard=castleArea(board,player.color(),x,y,s);
            if(yard!=null) drawCastleFloor(d,yard,s,Theme.player(player.color()));
            if(yard!=null && Accessibility.symbols()) drawCastleSymbol(d,yard,s,player.color());
            if(withoutHeroes) continue;
            for(Piece piece:player.pieces()) {
                if(piece.state()!=Piece.State.CASTLE && yard!=null) drawCastleShadow(d,piece,yard,s);
                if(hopping && piece.id().equals(hopPieceId)) continue;      // drawn by the hop animation
                if ((playback != null && playback.animation.hides(piece)) || hidesTutorialPiece(piece)) continue;
                if(waitsForCheetah(piece)) {
                    grouped.computeIfAbsent(session.cheetah().square(),id->new ArrayList<>()).add(piece);
                    continue;
                }
                if(piece.state()==Piece.State.CASTLE && yard!=null) {
                    // heroes waiting at home stand in a neat 2x2 group in the middle of their castle
                    double[] c=castleSpot(yard,piece.number(),s,Math.abs(d.getTransform().getScaleX()));
                    double diameter=c[2];
                    paintPiece(d,piece,c[0],c[1],diameter,
                        opponentSelectionIds.isEmpty() && session.legalPieceIds().contains(piece.id()),
                        opponentSelectionIds.contains(piece.id()));
                    hitTargets.add(new Hit(piece.id(),c[0],c[1],diameter*.6,diameter));
                } else if(piece.state()!=Piece.State.FINISHED) {
                    grouped.computeIfAbsent(piece.squareId(board),id->new ArrayList<>()).add(piece);
                }
            }
        }
        drawMoveTarget(d,board,x,y,s);
        double scaleNow=Math.abs(d.getTransform().getScaleX());
        // accessibility: bigger heroes on the track, but not bigger than their square
        double grow=fittingGrow(Accessibility.factor(Accessibility.Size.TOKEN_SIZE),s*.69,s,scaleNow);
        for(Map.Entry<String,List<Piece>> entry:grouped.entrySet()) {
            Board.Position pos=Board.Position.parse(entry.getKey());
            List<Piece> occupied=entry.getValue();
            PlayerColor blocker=blockOwner(occupied);
            if(blocker!=null) drawBlockMark(d,x+(pos.column()-1)*s,y+(pos.row()-1)*s,s,Theme.player(blocker));
            for(int i=0;i<occupied.size();i++) {
                Piece piece=occupied.get(i);
                double cx=x+(pos.column()-.5)*s,cy=y+(pos.row()-.5)*s;
                double heroGrow=grow, diameter=s*.69*grow, reach=-1;
                if(occupied.size()>1) {
                    double[] spot=sharedSpot(i,occupied.size(),s,Math.abs(d.getTransform().getScaleX()));
                    cx+=spot[0];
                    cy+=spot[1];
                    // heroes sharing a square grow less, so each one stays apart and can still be clicked on its own
                    heroGrow=fittingGrow(Math.min(Accessibility.factor(Accessibility.Size.TOKEN_SIZE),1.25),spot[2],s,scaleNow);
                    diameter=spot[2]*heroGrow;
                    reach=spot[3];
                }
                paintPiece(d, piece, cx, cy, diameter,
                        opponentSelectionIds.isEmpty()
                                && session.legalPieceIds().contains(piece.id()),
                        opponentSelectionIds.contains(piece.id()),heroGrow);
                hitTargets.add(new Hit(piece.id(),cx,cy,reach>0?reach:Math.max(diameter*.53,9),diameter));
            }
        }
        // Finished pieces stand inside the HOME triangle of their own colour: the first in its middle,
        // the next two in its outer corners and the last near the tip, big enough to see who is home.
        int mid=board.size()/2;
        double centerX=x+(mid+.5)*s,centerY=y+(mid+.5)*s;
        PlayerColor[] goal=goalColors(board.difficulty());
        double[][] side={{0,-1},{1,0},{0,1},{-1,0}};                  // top, right, bottom, left
        for(Player player:session.players()) {
            int k=Arrays.asList(goal).indexOf(player.color());
            if(k<0) continue;
            int count=0;
            for(Piece piece:player.pieces()) if(piece.state()==Piece.State.FINISHED
                    && !(hopping && piece.id().equals(hopPieceId)) && !hidesTutorialPiece(piece)) {
                double out=HOME_SPOTS[count][0]*s, along=HOME_SPOTS[count][1]*s;
                double cx=centerX+side[k][0]*out-side[k][1]*along;
                double cy=centerY+side[k][1]*out+side[k][0]*along;
                paintPiece(d, piece, cx, cy, s * HOME_HERO * Math.min(grow, 1.15), false, false, Math.min(grow, 1.15));
                count++;
            }
        }
        if(hopping && !drawHop(d,x,y,s)) repaint();   // hop finished: draw the hero in its real place next time
    }
    /** Places of the four finished heroes in a HOME triangle, in squares: {out from the centre, sideways}. */
    private static final double[][] HOME_SPOTS={{.94,0},{1.12,-.64},{1.12,.64},{.36,0}};
    private static final double HOME_HERO=.46;                     // size of a finished hero, in squares
    private void showTargetOf(String pieceId) {
        if(java.util.Objects.equals(hoverPieceId,pieceId)) return;
        hoverPieceId=pieceId;
        repaint();
    }
    /** Shows the square where the hero under the mouse will land, before the player clicks it. */
    private void drawMoveTarget(Graphics2D d,Board board,double x,double y,double s) {
        for(String target:hoverSquares()) drawMoveTarget(d,target,x,y,s);
    }
    /** The preview is only a help: when it fails, the board is still painted and its heroes can still be clicked. */
    private List<String> hoverSquares() {
        if(hoverPieceId==null) return List.of();
        try {
            return movePreview.apply(hoverPieceId);
        } catch(RuntimeException failure) {
            System.getLogger("Board").log(System.Logger.Level.WARNING,"No move preview for "+hoverPieceId,failure);
            hoverPieceId=null;                                         // once, not in every frame
            return List.of();
        }
    }
    private void drawMoveTarget(Graphics2D d,String target,double x,double y,double s) {
        Board.Position pos=Board.Position.parse(target);
        float pulse=pulse();
        double inset=s*.08, side=s-2*inset;
        Shape ring=new java.awt.geom.RoundRectangle2D.Double(x+(pos.column()-1)*s+inset,y+(pos.row()-1)*s+inset,side,side,s*.3,s*.3);
        Stroke old=d.getStroke();
        d.setColor(new Color(70,255,180,(int)(50+pulse*50)));
        d.fill(ring);
        d.setColor(new Color(14,120,84));
        d.setStroke(new BasicStroke((float)Math.max(2.5,s*.09)));
        d.draw(ring);
        d.setStroke(old);
    }
    /** 0..1 for the slow glow; a steady middle value when Reduce motion is on. */
    private float pulse() {
        return reducedMotion() ? .6f : (float)((Math.sin(glowPhase)+1)/2);
    }
    /**
     * The square ("row,column" as on the board) where this hero lands if it is clicked now, or null
     * when it cannot move: not this player's choice, not a legal hero, or a move of zero steps.
     * Only for the usual dice: Ludo 13 keeps its roll in D13Game, and its session has none.
     */
    String landingSquare(String pieceId) {
        if(pieceId==null || session==null || session.dice()==null || session.phase()!=GameSession.Phase.SELECT_PIECE
                || !session.legalPieceIds().contains(pieceId)) return null;
        Piece piece=session.findPiece(pieceId);
        if(piece==null) return null;
        List<String> route=piece.route(session.board());
        boolean leaving=piece.state()==Piece.State.CASTLE;             // a hero leaving the castle lands on its start square
        int index=leaving ? 0 : piece.pathIndex()+GameEngine.legalStepsFor(session,piece);
        if(index<0 || index>=route.size() || (!leaving && index==piece.pathIndex())) return null;
        return route.get(index);
    }
    /** The colour that has a Double Block on this square (two or more of its heroes stand on it), or null. */
    static PlayerColor blockOwner(List<Piece> occupied) {
        Map<PlayerColor,Integer> counts=new java.util.EnumMap<>(PlayerColor.class);
        for(Piece piece:occupied) if(counts.merge(piece.color(),1,Integer::sum)>=2) return piece.color();
        return null;
    }
    /**
     * Marks a Double Block: a wall in the team colour around the square, so it is clear that nobody passes it.
     * Only the edge is drawn: the square itself keeps its own look, so its icon stays readable.
     */
    private static void drawBlockMark(Graphics2D d,double x,double y,double s,Color team) {
        Stroke old=d.getStroke();
        double width=blockWallWidth(s), edge=width/2;                   // the wall sits on the square's own edge
        java.awt.geom.RoundRectangle2D wall=new java.awt.geom.RoundRectangle2D.Double(x+edge,y+edge,s-width,s-width,s*.2,s*.2);
        d.setColor(new Color(14,18,40));
        d.setStroke(new BasicStroke((float)width));
        d.draw(wall);
        d.setColor(team);                                              // bricks: a dashed line in the team colour on the dark wall
        d.setStroke(new BasicStroke((float)Math.max(1.2,width*.5),BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND,10f,
                new float[]{(float)(s*.16),(float)(s*.1)},0f));
        d.draw(wall);
        d.setStroke(old);
    }
    /** Thickness of the Double Block wall: thin, so the heroes inside keep most of the square. */
    static double blockWallWidth(double s) { return Math.max(2.5,s*.08); }

    /**
     * Offset x, offset y, diameter and click radius of hero {@code index} when {@code count} heroes share
     * a square. Two heroes stand side by side in the middle; three or four stand in a 2 x 2 grid;
     * five to nine (a crowded protected square) stand in a 3 x 3 grid, so no hero hides another.
     * The diameter stays on the small art at this display {@code scale}, because two big heroes would overlap.
     */
    static double[] sharedSpot(int index,int count,double s,double scale) {
        double small=SMALL_HERO_LIMIT/Math.max(scale,1e-6);
        if(count==2) {
            return new double[]{(index==0?-.21:.21)*s,.02*s,Math.min(s*.56,small),.21*s};   // click areas meet in the middle
        }
        if(count>4) {
            double diameter=Math.min(s*.34,small);
            int cell=index%9, rows=(Math.min(count,9)+2)/3;              // the used rows stay centred on the square
            return new double[]{(cell%3-1)*.3*s,(cell/3-(rows-1)/2.0)*.3*s,diameter,Math.max(diameter*.5,6)};
        }
        double diameter=Math.min(s*.46,small);
        return new double[]{((index%2==0)?-.22:.22)*s,((index/2%2==0)?-.22:.22)*s,diameter,Math.max(diameter*.53,9)};
    }
    /** Largest diameter (at display scale 1) that still uses the small hero art, see heroScale. */
    private static final double SMALL_HERO_LIMIT=38/1.3/BoardPanel.MAX_GROWTH*.999;
    // light ghosts of the heroes, cached by hero number, size, screen scale and team colour
    private final Map<String,java.awt.image.BufferedImage> shadowCache=new HashMap<>();
    /** Leaves a light ghost in the team colour in the castle spot of a hero that has left: its place waits for it. */
    private void drawCastleShadow(Graphics2D d,Piece piece,double[] yard,double s) {
        double scale=Math.max(Math.abs(d.getTransform().getScaleX()),1e-6);
        double[] c=castleSpot(yard,piece.number(),s,scale);
        double diameter=c[2];
        int box=(int)Math.ceil(diameter*2*scale);                    // in screen pixels, like the heroes themselves
        if(box<4) return;
        if(shadowCache.size()>64) shadowCache.clear();              // window was resized many times
        Color team=Theme.player(piece.color());
        Color light=Theme.isDeluxe()?Theme.blend(team,floor(),Theme.isDarkMode()?.62f:.56f):Theme.blend(team,Color.WHITE,.80f);
        java.awt.image.BufferedImage ghost=shadowCache.computeIfAbsent(piece.number()+"/"+box+"/"+scale+"/"+light.getRGB(),key->{
            java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(box,box,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=img.createGraphics();
            g.scale(scale,scale);
            paintHero(g,piece.number(),Color.GRAY,box/2.0/scale,box/2.0/scale,diameter,false);
            g.setTransform(new AffineTransform());
            g.setComposite(AlphaComposite.SrcIn);                     // keep the hero's shape, paint it one light team colour
            g.setColor(light);
            g.fillRect(0,0,box,box);
            g.dispose();
            return img;
        });
        Point2D at=d.getTransform().transform(new Point2D.Double(c[0],c[1]),null);
        Graphics2D pixels=(Graphics2D)d.create();
        pixels.setTransform(new AffineTransform());
        pixels.drawImage(ghost,(int)Math.round(at.getX()-box/2.0),(int)Math.round(at.getY()-box/2.0),null);
        pixels.dispose();
    }
    /** Bounds of a player's castle in pixels {left, top, width, height}, or null if the board has none. */
    static double[] castleArea(Board board,PlayerColor color,double x,double y,double s) {
        int minR=Integer.MAX_VALUE,minC=Integer.MAX_VALUE,maxR=-1,maxC=-1;
        String name=color.name().toLowerCase(Locale.ROOT);
        for(Board.Cell cell:board.cells()) {
            if(!"castle".equals(cell.type())||!name.equals(cell.color())) continue;
            Board.Position p=Board.Position.parse(cell.id());
            minR=Math.min(minR,p.row());maxR=Math.max(maxR,p.row());
            minC=Math.min(minC,p.column());maxC=Math.max(maxC,p.column());
        }
        if(maxR<0) return null;
        return new double[]{x+(minC-1)*s,y+(minR-1)*s,(maxC-minC+1)*s,(maxR-minR+1)*s};
    }
    /** Diameter that draws a hero with exactly {@code pixel} screen pixels per art pixel (see heroScale). */
    static double diameterForPixel(int pixel,double scale) {
        return (pixel+.5)/MAX_GROWTH*38/1.3/Math.max(scale,1e-6);
    }
    /**
     * Where a hero waiting in its castle stands and how big it is drawn: {centre x, centre y, diameter}.
     * The size is the largest whole number of screen pixels per art pixel for which the hero above (knight or wizard)
     * and the hero below it (lancer or archer) both fit inside the white castle, measured on the drawn pixels themselves.
     */
    static double[] castleSpot(double[] yard,int number,double s,double scale) {
        scale=Math.max(scale,1e-6);
        double inside=(Math.min(yard[2],yard[3])-2*CASTLE_MARGIN*s)*scale;   // white part of the castle, in screen pixels
        int pixel=1;
        while(castleColumnRows(0,3)*(pixel+1)+CASTLE_GAP*(pixel+1)<=inside
                && castleColumnRows(1,2)*(pixel+1)+CASTLE_GAP*(pixel+1)<=inside) pixel++;
        int top=leftInCastle(number)?0:1, bottom=top==0?3:2;    // the tall wizard stands above the short archer
        double spare=inside-(castleColumnRows(top,bottom)+CASTLE_GAP)*pixel;
        double whiteTop=(yard[1]+yard[3]/2)*scale-inside/2;
        double inkTop=number<2 ? whiteTop+spare/3 : whiteTop+inside-spare/3-(inkRows(number)+1)*pixel;
        double centreY=(inkTop-INK_TOP[number]*pixel+HEROES[number].length*pixel*.55)/scale;   // see paintHeroPixels
        double centreX=yardSpot(yard,number)[0];
        return new double[]{centreX,centreY,diameterForPixel(pixel,scale)};
    }
    private static final double CASTLE_MARGIN=.25;            // the coloured frame around the white castle, in squares (thin: more room for the heroes)
    private static final int CASTLE_GAP=0;                    // the ground shadow row already keeps the two rows apart
    private static int inkRows(int number) { return INK_BOTTOM[number]-INK_TOP[number]+1; }
    /** Art rows of two heroes standing one above the other, each with its one-row ground shadow. */
    private static int castleColumnRows(int above,int below) {
        return inkRows(above)+1+inkRows(below)+1;
    }
    /** A soft plain rug in the team colour under the four castle spots, so the castle reads as the team's hall. */
    private static void drawCastleFloor(Graphics2D d,double[] yard,double s,Color team) {
        double margin=CASTLE_MARGIN*s, w=yard[2]-2*margin, h=yard[3]-2*margin;
        if(w<=0 || h<=0) return;
        double rugW=w-s*.3, rugH=h-s*.3, left=yard[0]+yard[2]/2-rugW/2, top=yard[1]+yard[3]/2-rugH/2;
        Shape rug=new RoundRectangle2D.Double(left,top,rugW,rugH,s*.5,s*.5);
        Color cloth=Theme.isDeluxe()?Theme.blend(team,floor(),Theme.isDarkMode()?.78f:.76f):Theme.blend(team,Color.WHITE,.90f);
        Graphics2D g=(Graphics2D)d.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        Rectangle bounds=rug.getBounds();
        KeptPicture.paint(g,bounds,List.of("rug",left-bounds.x,top-bounds.y,rugW,rugH,cloth),picture->{
            picture.setColor(cloth);
            picture.fill(rug);
        });
        g.dispose();
    }
    static double[] yardSpot(double[] a,int number) {
        // a little left of the middle: every hero holds its weapon on its right side
        double cx=a[0]+a[2]*.48,cy=a[1]+a[3]/2,dx=a[2]*.215,dy=a[3]*.215;
        return new double[]{cx+(leftInCastle(number)?-dx:dx),cy+(number<2?-dy:dy)};
    }
    /** Knight above lancer on the left, wizard above archer on the right: a tall hero always stands above a short one. */
    static boolean leftInCastle(int number) {
        return number==0 || number==3;
    }
    /**
     * Each player's four pieces are four pixel heroes: 1 knight (sword + shield), 2 wizard (staff),
     * 3 archer (bow), 4 lancer (spear). Knights wear black armour; their clothes are the player's colour.
     * Letters: O outline, E eyes, X clothes, H/D clothes light/dark, S/T/s black armour (mid/shine/dark),
     * K/k skin, M hair, G gold, B boots, W wood, N/n dark cloth, L white, P magic glow, R mouth.
     */
    private static final String[][] HEROES = {
        // Knight
        {"................................",
         "................................",
         "................................",
         "................................",
         ".........OOOOOOOOOO.............",
         ".......OOOOOOOOOOOOOO...........",
         ".......OOMMMMMMMMMMOO...........",
         ".....OOMMMMMMMMMMMMMMOO.........",
         ".....OOMMMMMMMMMMMMMMOO.........",
         "....OOMMMMMMMMMMMMMMMMOO........",
         "....OOXXXXXXXXXXXXXXXXOO........",
         "....OOXXXXXXXXXXXXXXXXOO........",
         "....OOMMKKEEKKKKEEKKMMOO....OO..",
         "....OOMMKKEEKKKKEEKKMMOO...OOOO.",
         "....OOMMKKKKRRRRKKKKMMOO...OTTO.",
         ".....OOMKKKKRRRRKKKKMOO...OOTTOO",
         "......OOOKKKKKKKKKKOOO....OOTTOO",
         "......OOOOKKKKKKKKOOOO....OOTTOO",
         ".....OGGXXXXXXXXXXXXGGO...OOTTOO",
         "...OOOGGXXXXXXXXXXXXGGOO..OOTTOO",
         "...OSSOOXXHHXXXXDDXXOOSSOOOOTTOO",
         ".OOSSSSOOXHHXXXXDDXXOOSSOOOOTTOO",
         ".OOSTTSOOXXXXGGXXXXXOOSSOOOOTTOO",
         "OOSSTTSSOOXXGGGGXXXXOOSSOOOOTTOO",
         "OOSSXXSSOOXXGGGGDXXXOOKKOOGGGGGG",
         "OOSSXXSSOOXXXGGGDDXXOOKKOOGGGGGG",
         "OOSSXXSSOOXXXXXXDDXXOOOOOOOOWWOO",
         "OOSSXXSSOOXXXXXDDDDXOOOOOOOOWWO.",
         "OOsSSSSsOODDDDDDDDDDOOO..OOOOOO.",
         ".OOsSSsOOODDDDDDDDDDOO.....OO...",
         ".OOOOOOOOOGGGGGGGGGGOO..........",
         "...OOOOOOOGGGGGGGGGGOO..........",
         ".....OOOOSSSOOOOSSSSOO..........",
         "......OOSSSSOOOOOSSSOOO.........",
         "......OOSSSsOO..OSSSsOO.........",
         ".....OOOSSssOO..OOSSssOOO.......",
         ".....OBBBBBBOO..OOBBBBBBO.......",
         "....OOBBBBBOOO..OOOBBBBBOO......",
         "....OOOOOOOOOO..OOOOOOOOOO......",
         ".....OOOOOOOO....OOOOOOOO......."},
        // Wizard
        {"..................OO..............",
         ".................OOOO.............",
         ".................OXXO.............",
         "...............OOXXXOO............",
         "...............OOXXHOO............",
         ".............OOXXXHHOO............",
         ".............OOXXXHHOO............",
         "...........OOXXXXXXHOOO...........",
         "...........OOXXXXXXXDOO...........",
         ".........OOXXXXXXXXXXDDOO.........",
         ".........OXXXXGGXXXXXDDDO.........",
         ".......OOOXXXXGGXXXXXXDDOOO.......",
         "....OOOOOOOOOOOOOOOOOOOOOOOO......",
         "....OOOOOOOOOOOOOOOOOOOOOOOOO.....",
         ".......OOOOKKKKKKKKKkOOOO...OO....",
         "........OOKKKKKKKKKKkkOO....OOO...",
         "........OOKKEEKKKKEEkkOO...OPPO...",
         "........OOKKEEKKKKEEkkOO..OOPPOO..",
         "........OOLLKKKKKKKKLLOO..OOPPOO..",
         "........OOLLLKKKKKKLLLOO...OPPOOO.",
         "........OOLLLLLLLLLLLLOO...OOOWWO.",
         ".......OOOLLLLLLLLLLLLOOO...OOWWOO",
         ".......OOXXXOLLLLLLOXXXOO...OOWWOO",
         ".....OOXXXXXXOLLLLOXXXXXXO..OOWWO.",
         ".....OOXXXHHXXLLLLXXXXDDXOOOKKOOO.",
         "....OOXXXHHHXXLLLLXXXXDDXXOOKKOO..",
         "....OOXXHHHXXXGGXXXXXXDDXXOOWWOO..",
         "....OOXXHHXXXXGGXXXXXXDDXOOOWWWOO.",
         "....OOKKOOXXXXGGXXXXXXDDOO..OWWWO.",
         ".....OKKOOXXXXGGXXXXXDDOO...OOWWOO",
         ".....OOOOOXXXXGGXXXXDDOO....OOWWOO",
         "......OOOXXXXXGGXXXXDDOO....OOWWOO",
         "......OOOXXXXXXXXXXXXDDOO...OOWWOO",
         ".....OOXXXXXXXXXXXXXXXXDDO..OOWWOO",
         ".....OXXXXXXXXXXXXXXXXXDDDOOOOWWOO",
         "....OOXXXXXXXXXXXXXXXXXXDDOOOOWWO.",
         "....OOOOBBOOOOOOOOOOBBOOOO..OOOOO.",
         ".....OOOBBOOOOOOOOOOBBOOO....OO..."},
        // Archer
        {"...........OOOOOOOO.................",
         ".........OOOOOOOOOOOO...............",
         ".........OOXXXXXXXXOO...............",
         ".......OOXXXXXXXXXXXOOO.............",
         ".......OOXXXHHXXXXXXDOO.............",
         "......OOXXXXHHXXXXXXXDOO............",
         "......OOXXXOKKKKKKOXXXOO....OO......",
         "......OOXXOKKKKKKKKOXXOO...OOOO.....",
         "......OOXXKKEEKKEEKKXXOO...OWWO.....",
         "......OOXXKKEEKKEEKKXXOO..OOWWOOO...",
         "......OOXXKKKKKKkkKKXXOO..OOWWOOO...",
         "......OOXXKKKKKKkkKKXXOO..OOWWOOOO..",
         "......OODDOKKKKKKKKODDOO..OOWW.OOOLL",
         ".......ODDOOKKKKKKOODDO...OOWW..OOLL",
         "........OOOOXXXXXXOOOO....OOWW..OOLL",
         "........OOOXXXXXXXXOOO....OOWW..OOLL",
         ".......OOXXXXNNXXXXXXOO...OOWW..OOLL",
         ".....OOXXXXXNNNNXXXXXXXO..OOWW..OOLL",
         ".....OOXHHXXNNNNXXXXDDXXOOOOWW..OOLL",
         "....OOXXHHXXNNNNXXXXDDXXOOOOWW..OOLL",
         "....OOKKOOXXGGGGGGXXDDOOKKOOWW..OOLL",
         "....OOKKOOXXXGGGGGXXDDOOKKOOWW..OOLL",
         "....OOKKOOXXXXNNXXXXDDOO..OOWW..OOLL",
         ".....OKKOOXXXXNNXXXXDDOO..OOWW.OOOLL",
         ".....OOOOOXXXXNNXXXXDDOO..OOWWOOOO..",
         ".......OOOXXXXNNXXXXDDOO...OWWOOO...",
         ".......OOOXXXXXXXXXXDDOO...OOOO.....",
         "........OOXXXXXXXXXDXDOO....OO......",
         "........OODXXXXOOODXDXOO............",
         "........OODDXXOOOOODXXOOO...........",
         "........OONNNNOO..OONNNOO...........",
         ".......OOONNNNOO..OONNNNOOO.........",
         ".......OBBBBBBOO..OOBBBBBBO.........",
         "......OOBBBBBOOO..OOOBBBBBOO........",
         "......OOOOOOOOOO..OOOOOOOOOO........",
         ".......OOOOOOOO....OOOOOOOO........."},
        // Lancer
        {"........................................",
         "........................................",
         "..................................OO....",
         ".................................OOOO...",
         "................OOOOOOOO.........OTTO...",
         "..............OOOOOOOOOOOO......OOTTOO..",
         "..............OOMMMMMMMMOO......OOSSOO..",
         ".............OOMMMMMMMMMMOO......OSSO...",
         ".............OOXXXXXXXXXXOO.......WW....",
         ".............OOXXXXXXXXXXOO.......WW....",
         ".............OOKKEEKKEEKKOO.......WW....",
         ".............OOKKEEKKEEKKOO.......WW....",
         ".............OOKKKKRRKKKKOO.......WW....",
         "..............OOKKKRRKKKOO........WW....",
         "..............OOKKKKKKKKO.........WW....",
         "................OOKKKKOOO.........WW....",
         "...............OOOOOOOOO..........WW....",
         "...............OOOOOOOOOO.........WW....",
         "...........OOOOXXXXXXXXXXXOOO.....WW....",
         ".........OOOOOXXXXXXXXXXXXOOOOO...WW....",
         ".........OSSOOXXHHXXXXXXXDOOSSO...WW....",
         ".......OOSSSOOXXHHXXXXXXDDOOSSSOO.WW....",
         ".......OOSSSOOXXXXXGGXXXDDOOSSSOOOWW....",
         "......OOSSSSOOXXXGGGGGGXDDOOSSSSOOWW....",
         "......OOsSSSOOXXGGGGGGGGDDOOSSSsOOWW....",
         "......OOssSOOOXXGGGGGGGGDDOOOSssOOOW....",
         "......OOKKOOOOXXXGGGGGGXDDOOOOKKOOOO....",
         ".......OKKOOOOXXXXXGGXXXDDOOOOKKOOO.....",
         ".......OOO..OOXXXXXXXXXXDDOO..OOO.......",
         "........OO..OOXXXXXXXXXXDDOO..OO........",
         "............OOGGGGGGGGGGGGOO............",
         "............OOGGGGGGGGGGGGOO............",
         "............OOSSSSOOOOSSSSOO............",
         "............OOSSSSOOOOOSSSOOO...........",
         "............OOSSSsOO..OSSSsOO...........",
         "...........OOOSSssOO..OOSSssOOO.........",
         "...........OBBBBBBOO..OOBBBBBBO.........",
         "..........OOBBBBBOOO..OOOBBBBBOO........",
         "..........OOOOOOOOOO..OOOOOOOOOO........",
         "...........OOOOOOOO....OOOOOOOO........."}};
    /** Column of each sprite's body centre (the weapon makes the sprites different widths). */
    private static final int[] HERO_CENTRE = {14,16,15,19};

    /**
     * Small versions of the same four heroes for small squares (same letters as HEROES).
     * They are drawn with whole screen pixels, so each eye is one clear, equal pixel.
     */
    static final String[][] COMPACT_HEROES = {
        // Knight
        {".....................",
         "......OOOOOOO........",
         ".....OMMMMMMMO.......",
         "....OMMMMMMMMMO......",
         "....OXXXXXXXXXO...O..",
         "....OMKKKKKKKMO..OTO.",
         "....OMKEKKKEKMO..OTO.",
         "....OMKKKRKKKMO..OTO.",
         ".....OKKKKKKKO...OTO.",
         "......OOOOOOO....OTO.",
         "...OOGXXXXXXXGOO.OTO.",
         "..OSSOXHXXXXDOSSOOTO.",
         ".OSTSOXHXGXXDOSSOGGGO",
         ".OSTSOXHGGGXDOKKOOWO.",
         ".OSXSOXXXGXDDOKKO.WO.",
         ".OSXSOXXXXXDDOOOO.OO.",
         ".OsSsODDDDDDDO.......",
         "..OOOOGGGGGGGO.......",
         ".....OSSSOSSSO.......",
         ".....OSSSOSSSO.......",
         ".....OSSsOSSsO.......",
         "....OBBBBOBBBBO......",
         "....OBBBBOBBBBO......",
         "....OOOOOOOOOOO......"},
        // Wizard
        {".........O............",
         "........OXO...........",
         "........OXHO..........",
         ".......OXXHO..........",
         ".......OXXXDO.........",
         "......OXXXXDO.........",
         "......OGGGGGO.........",
         "...OOOOOOOOOOOOO......",
         ".....OKKKKKKKO....OO..",
         ".....OKEKKKEKO...OPPO.",
         ".....OLKKKKKLO...OPPO.",
         ".....OLLKRKLLO....OWO.",
         ".....OLLLLLLLO....OWO.",
         "....OXOLLLLLOXO...OWO.",
         "...OXXXOLLLOXXXO..OWO.",
         "...OXHXXOLOXXDXO.OKKO.",
         "...OKKXXXGXXXDXO..OWO.",
         "...OKKXXXGXXXDDO..OWO.",
         "...OOXXXXGXXXXDO..OWO.",
         "....OXXXXGXXXXDO..OWO.",
         "...OXXXXXXXXXXDDO.OWO.",
         "..OXXXXXXXXXXXXDDOOWO.",
         "..OOOBBOOOOOOBBOOOOOO.",
         "....OOO......OOO......"},
        // Archer
        {"......OOOOOOO..........",
         ".....OXXXXXXXO.........",
         "....OXXHXXXXXDO........",
         "....OXOKKKKKOXO...OO...",
         "....OXKEKKKEKXO..OWO...",
         "....OXKKKKKKKXO..OWOOL.",
         "....OXKKKRKKKXO..OW.OL.",
         ".....ODOKKKODO...OW.OL.",
         "......OOOOOOO....OW.OL.",
         ".....OXXNNNXXO...OW.OL.",
         "....OXHXNNNXDXO..OW.OL.",
         "...OXHXXGGGXDXXO.OW.OL.",
         "...OKOXXXNXXDOKKOOW.OL.",
         "...OKOXXXNXXDO...OWOOL.",
         "....OOXXXNXXDO...OWOO..",
         ".....OXXXXXDDO...OO....",
         ".....ODXXOXXDO.........",
         ".....ONNNONNNO.........",
         ".....ONNNONNNO.........",
         "....OBBBBOBBBBO........",
         "....OBBBBOBBBBO........",
         "....OOOOOOOOOOO........"},
        // Lancer
        {"....................O...",
         "...................OTO..",
         "...................OTO..",
         ".......OOOOOOO.....OSO..",
         "......OMMMMMMMO.....W...",
         "......OXXXXXXXO.....W...",
         "......OKEKKKEKO.....W...",
         "......OKKKRKKKO.....W...",
         ".......OKKKKKO......W...",
         "........OOOOO.......W...",
         "....OOOOXXXXXOOOO...W...",
         "...OSSOXHXXXXDOSSO..W...",
         "..OSSSOXHXGXXDOSSSO.W...",
         "..OsSSOXXGGGXDOSSsO.W...",
         "..OKKOOXXXGXXDOOKKOOW...",
         "..OKKO.OXXXXDO.OKKOOW...",
         ".......OGGGGGO......W...",
         ".......OSSOSSO......W...",
         ".......OSSOSSO......W...",
         ".......OSsOSsO......W...",
         "......OBBBOBBBO.....W...",
         "......OOOOOOOOO.....O..."}};
    /** Column of each small sprite's body centre (the column between the two eyes). */
    static final int[] COMPACT_CENTRE = {9,9,9,10};
    /** First and last art row of each big hero that holds any pixel (some heroes have empty rows above the head). */
    private static final int[] INK_TOP=new int[HEROES.length], INK_BOTTOM=new int[HEROES.length];
    static {
        for(int i=0;i<HEROES.length;i++) {
            INK_TOP[i]=-1;
            for(int row=0;row<HEROES[i].length;row++) if(!HEROES[i][row].replace(".","").isBlank()) {
                if(INK_TOP[i]<0) INK_TOP[i]=row;
                INK_BOTTOM[i]=row;
            }
        }
    }
    /** First column of each small sprite's resting weapon. */
    private static final int[] COMPACT_WEAPON_COLUMN = {17,17,17,19};
    /** Rows of the big and the small art used to compare sizes (the tallest hero of each set). */
    static final int BIG_ROWS = 40, SMALL_ROWS = 24;

    /** Which art and how many whole screen pixels per art pixel. */
    record HeroScale(boolean compact, int pixel) {}

    /**
     * Chooses the art for a hero whose big art pixel would be {@code unit} screen pixels.
     * A hero may be drawn up to 20% taller than wanted, never more, so it does not cover the
     * next square: the big art when one whole pixel per art pixel fits, otherwise the small art.
     */
    static HeroScale heroScale(double unit) {
        double allowed = BIG_ROWS * Math.max(unit, 0) * MAX_GROWTH;
        if (allowed >= BIG_ROWS) return new HeroScale(false, (int) Math.floor(allowed / BIG_ROWS));
        return new HeroScale(true, Math.max(1, (int) Math.floor(allowed / SMALL_ROWS)));
    }
    static final double MAX_GROWTH = 1.2;
    private static final int HERO_EXTENT=drawnExtent(HEROES), COMPACT_EXTENT=drawnExtent(COMPACT_HEROES);

    /**
     * Hero size from the accessibility panel, made smaller where needed so the hero (with its ground shadow) is not
     * bigger than the square it stands on. {@code normal}: the diameter of the hero without the bigger size;
     * {@code square}: the side of the square; {@code scale}: the screen scale. Never below 1: a hero is never drawn
     * smaller than its normal size, it only grows less (or not at all) on a small board.
     */
    static double fittingGrow(double grow,double normal,double square,double scale) {
        if(grow<=1) return grow;
        HeroScale size=heroScale(normal*1.3/38.0*scale);
        int largest=size.compact()?COMPACT_EXTENT:HERO_EXTENT;
        double fits=square*scale/(largest*(double)size.pixel());
        return Math.max(1,Math.min(grow,fits));
    }
    /** The biggest drawn height (down to the ground shadow below the art) or width of any hero, in art pixels. */
    private static int drawnExtent(String[][] arts) {
        int largest=0;
        for(String[] art:arts) {
            int top=art.length,left=Integer.MAX_VALUE,right=-1;
            for(int row=0;row<art.length;row++) for(int col=0;col<art[row].length();col++) {
                if(art[row].charAt(col)=='.') continue;
                top=Math.min(top,row);
                left=Math.min(left,col);
                right=Math.max(right,col);
            }
            largest=Math.max(largest,Math.max(art.length+1-top,right-left+1));
        }
        return largest;
    }

    /** Faded pixel stone castle (closed gate, team flags) for a colour nobody plays. Grid: 26 x 24 pixels. */
    private void drawClosedCastle(Graphics2D d,PlayerColor color,double[] yard,double s) {
        double u=Math.max(1,Math.floor(Math.min(yard[2],yard[3]-0)*.86/28));
        double ox=Math.round(yard[0]+yard[2]/2-13*u), oy=Math.round(yard[1]+yard[3]/2-12*u);
        Color team=Theme.player(color), stone=new Color(168,176,196), brick=new Color(196,203,220);
        Color ink=new Color(14,18,40), gate=new Color(60,64,84), bars=new Color(110,116,140);
        Object aa=d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        Composite oldComposite=d.getComposite();
        d.setColor(new Color(255,255,255,130));                                   // fade the whole yard: colour not in the game
        d.fill(new Rectangle2D.Double(yard[0],yard[1],yard[2],yard[3]));
        d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,.45f));  // faded castle
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        int[][] blocks={{6,10,14,13},{10,4,6,8},{1,7,5,16},{20,7,5,16}};      // wall, keep, left tower, right tower
        for(int[] b:blocks) {
            castleBox(d,ox,oy,u,b[0],b[1],b[2],b[3],stone,ink);
            for(int i=0;i<b[2];i+=2) castleBox(d,ox,oy,u,b[0]+i,b[1]-1,1,1,stone,ink);   // battlements
        }
        int[][] bricks={{8,13},{15,15},{2,12},{22,17},{3,18},{12,7},{17,12}};
        for(int[] b:bricks) castlePixel(d,ox,oy,u,b[0],b[1],2,1,brick);
        int[][] flags={{3,3,6},{22,3,6},{13,0,3}};                               // pole x, top, bottom
        for(int[] f:flags) { castlePixel(d,ox,oy,u,f[0],f[1],1,f[2]-f[1],ink); castlePixel(d,ox,oy,u,f[0]+1,f[1],3,2,team); }
        castlePixel(d,ox,oy,u,12,5,2,2,ink); castlePixel(d,ox,oy,u,2,10,1,2,ink); castlePixel(d,ox,oy,u,23,10,1,2,ink);   // windows
        castleBox(d,ox,oy,u,10,16,6,7,gate,ink);                                   // closed gate
        for(int i=10;i<16;i+=2) castlePixel(d,ox,oy,u,i,16,1,7,bars);
        castlePixel(d,ox,oy,u,10,18,6,1,bars); castlePixel(d,ox,oy,u,10,21,6,1,bars);
        castleBox(d,ox,oy,u,11,11,4,4,team,ink);                                   // team shield
        castlePixel(d,ox,oy,u,12,12,2,2,Theme.blend(team,Color.WHITE,.5f));
        d.setComposite(oldComposite);
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,aa);
    }
    private void castlePixel(Graphics2D d,double ox,double oy,double u,int x,int y,int w,int h,Color c) {
        d.setColor(c); d.fill(new Rectangle2D.Double(ox+x*u,oy+y*u,w*u,h*u));
    }
    private void castleBox(Graphics2D d,double ox,double oy,double u,int x,int y,int w,int h,Color fill,Color ink) {
        castlePixel(d,ox,oy,u,x-1,y-1,w+2,h+2,ink); castlePixel(d,ox,oy,u,x,y,w,h,fill);
    }

    private void drawHero(Graphics2D d,Piece p,double cx,double cy,double diameter,double grow) {
        // a little life: the heroes blink now and then (each one at its own moment)
        int phase=Math.floorMod(p.id().hashCode(),40);
        paintDressed(d,p.number(),Theme.player(p.color()),cx,cy,diameter,
                (lifeTick+phase)%30==0 && !reducedMotion(),grow,session==null ? null : session.appearance(p.color()));
    }
    /** Paints hero number {@code number} (0 knight, 1 wizard, 2 archer, 3 lancer) centred on (cx,cy); also used outside the board. */
    static void paintHero(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,boolean blink) {
        paintHero(d, number, outfit, cx, cy, diameter, blink, true);
    }

    // In combat the moving weapon is drawn at the hand. Omit its resting artwork.
    private static final int[] WEAPON_COLUMN = {26, 28, 27, 33};
    static void paintHero(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,
                          boolean blink, boolean restingWeapon) {
        paintHero(d,number,outfit,cx,cy,diameter,blink,restingWeapon,1);
    }
    /** {@code grow} above 1 (hero size in the accessibility panel): every art pixel is that much bigger, so
     *  each size step shows, instead of jumping to the next whole pixel. {@code diameter} already counts it. */
    static void paintHero(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,
                          boolean blink, boolean restingWeapon, double grow) {
        paintHero(d,number,outfit,cx,cy,diameter,blink,restingWeapon,grow,null);
    }
    static void paintDressed(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,
                             boolean blink,double grow,ShopItem item) {
        paintHero(d,number,outfit,cx,cy,diameter,blink,true,grow,item);
    }
    static void paintHero(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,
                                  boolean blink,boolean restingWeapon,double grow,ShopItem item) {
        java.awt.image.BufferedImage sprite=null;
        AffineTransform at=d.getTransform();
        double scale=at.getScaleX();
        String[] art=HEROES[Math.floorMod(number,HEROES.length)];
        // the hero fits in cx,cy +- reach (whole-pixel art can be up to 20% taller; the small art is at least 24 pixels)
        double reach=Math.max(Math.max(art.length,art[0].length())*diameter*1.3/38.0*1.25,26/Math.max(Math.abs(scale),1e-6))+4;
        int side=(int)Math.ceil(2*reach*scale)+2;
        int left=(int)Math.floor(at.getTranslateX()+(cx-reach)*scale), top=(int)Math.floor(at.getTranslateY()+(cy-reach)*scale);
        boolean plain=scale>0 && scale==at.getScaleY() && at.getShearX()==0 && at.getShearY()==0 && side<=1024
                && d.getComposite() instanceof AlphaComposite c && c.getRule()==AlphaComposite.SRC_OVER && c.getAlpha()==1f;
        if(plain) {
            // A hero that stands still is asked for again with exactly the same key: from the second
            // time on it is copied from an image. A moving hero has a new key each frame and is painted directly.
            HeroKey key=new HeroKey(Math.floorMod(number,HEROES.length),outfit.getRGB(),diameter,grow,blink,restingWeapon,scale,
                    at.getTranslateX()+cx*scale-left,at.getTranslateY()+cy*scale-top,item);
            synchronized(HERO_SPRITES) {
                sprite=HERO_SPRITES.get(key);
                if(sprite==null) {
                    if(HERO_SPRITES.size()>400) HERO_SPRITES.clear();
                    HERO_SPRITES.put(key,SEEN_ONCE);
                } else if(sprite==SEEN_ONCE) {
                    sprite=new java.awt.image.BufferedImage(side,side,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g=sprite.createGraphics();
                    g.setRenderingHints(d.getRenderingHints());
                    g.translate(-left,-top);
                    g.transform(at);                                  // same pixel grid as painting on the screen
                    paintHeroPixels(g,number,outfit,cx,cy,diameter,blink,restingWeapon,grow,item);
                    g.dispose();
                    HERO_SPRITES.put(key,sprite);
                }
            }
        }
        if(sprite==null || sprite==SEEN_ONCE) {
            paintHeroPixels(d,number,outfit,cx,cy,diameter,blink,restingWeapon,grow,item);
            return;
        }
        Graphics2D pixels=(Graphics2D)d.create();
        pixels.setTransform(new AffineTransform());
        pixels.drawImage(sprite,left,top,null);
        pixels.dispose();
    }
    private record HeroKey(int who,int outfit,double diameter,double grow,boolean blink,boolean restingWeapon,
                           double scale,double offsetX,double offsetY,ShopItem item) {}
    private static final Map<HeroKey,java.awt.image.BufferedImage> HERO_SPRITES=new HashMap<>();
    private static final java.awt.image.BufferedImage SEEN_ONCE=
            new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);

    private static void paintHeroPixels(Graphics2D d,int number,Color outfit,double cx,double cy,double diameter,
                          boolean blink, boolean restingWeapon, double grow, ShopItem item) {
        if (item!=null) {
            ShopSprites.soldier(d,item,outfit,cx,cy,diameter);
            return;
        }
        int who=Math.floorMod(number,HEROES.length);
        Color ink=new Color(14,18,40);
        // Work in whole screen pixels: every art pixel becomes k x k screen pixels, so no pixel is
        // dropped or doubled and both eyes always come out the same size.
        AffineTransform at=d.getTransform();
        double scale=Math.abs(at.getScaleX());
        boolean grid=scale>0 && scale==Math.abs(at.getScaleY()) && at.getShearX()==0 && at.getShearY()==0;
        grow=Math.max(1,grow);
        HeroScale size=heroScale(diameter/grow*1.3/38.0*(grid?scale:1));   // the art and pixel size of the normal hero
        String[] art=size.compact()?COMPACT_HEROES[who]:HEROES[who];
        int weapon=size.compact()?COMPACT_WEAPON_COLUMN[who]:WEAPON_COLUMN[who];
        int rows=art.length, above=0, before=0;             // the look may stand out over the hero and beside it
        int k=size.pixel();
        double kk=k*grow;                                   // screen pixels per art pixel (k when grow is 1)
        int body=(size.compact()?COMPACT_CENTRE[who]:HERO_CENTRE[who])+before;
        Point2D centre=grid?at.transform(new Point2D.Double(cx,cy),null):new Point2D.Double(cx,cy);
        Graphics2D g=(Graphics2D)d.create();
        try {
            if(grid) g.setTransform(new AffineTransform());
            int ox=(int)Math.round(centre.getX()-body*kk);
            int oy=(int)Math.round(centre.getY()-(rows*.55+above)*kk);
            int wide=Math.max(6,(int)Math.round(rows*.5)), narrow=wide-4;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            // ground shadow in whole pixels: a wide row under the feet and a narrower row below it
            g.setColor(new Color(10,15,40,62));
            fillCells(g,ox,oy,kk,body-wide/2,art.length-1,wide);
            fillCells(g,ox,oy,kk,body-narrow/2,art.length,narrow);
            for(int row=0;row<art.length;row++) for(int col=0;col<art[row].length();col++) {
                if (!restingWeapon && col >= weapon) continue;
                char ch=art[row].charAt(col);
                Color c=heroColor(ch,outfit,ink);
                if(c==null) continue;
                if(ch=='E') {
                    boolean twoRows=at(art,row+1,col)=='E' || at(art,row-1,col)=='E';
                    if(blink && (!twoRows || at(art,row+1,col)=='E')) c=heroColor(twoRows?'K':'k',outfit,ink);
                } else if(ch=='O') {
                    c=innerOutline(art,row,col,outfit,ink);      // softer lines inside the hero
                } else if(!isSkin(ch)) {
                    boolean top=!isFill(at(art,row-1,col)), left=!isFill(at(art,row,col-1));
                    boolean bottom=!isFill(at(art,row+1,col)), right=!isFill(at(art,row,col+1));
                    if(top||left) c=Theme.blend(c,new Color(255,250,235),top&&left?.30f:.16f);   // light from the top-left
                    if(bottom||right) c=Theme.blend(c,ink,bottom&&right?.28f:.15f);              // shade at the bottom-right
                }
                g.setColor(c);
                fillCells(g,ox,oy,kk,col,row,1);
                if(ch=='E' && !blink && at(art,row-1,col)!='E' && at(art,row,col-1)!='E') {  // a little shine in each eye
                    int shine=at(art,row,col+1)=='E'?(int)Math.ceil(kk*.55):(int)(kk/2);          // a one-pixel eye keeps its dark centre
                    if(shine>0) {
                        g.setColor(Color.WHITE);
                        g.fillRect(ox+(int)Math.round(col*kk),oy+(int)Math.round(row*kk),shine,shine);
                    }
                }
            }
        } finally {
            g.dispose();
        }
    }
    /** Fills {@code count} art pixels of one row; with a fractional size each edge is rounded to the screen pixel. */
    private static void fillCells(Graphics2D g,int ox,int oy,double k,int col,int row,int count) {
        int x0=ox+(int)Math.round(col*k), x1=ox+(int)Math.round((col+count)*k);
        int y0=oy+(int)Math.round(row*k), y1=oy+(int)Math.round((row+1)*k);
        g.fillRect(x0,y0,x1-x0,y1-y0);
    }
    /** Base colour of one letter of the hero art (see HEROES). */
    private static Color heroColor(char ch,Color outfit,Color ink) {
        return switch(ch) {
            case 'O', 'E' -> ink;
            case 'X' -> outfit;
            case 'H' -> Theme.blend(outfit,Color.WHITE,.45f);
            case 'D' -> Theme.blend(outfit,ink,.35f);
            case 'S' -> new Color(78,84,110);
            case 'T' -> new Color(160,170,200);
            case 's' -> new Color(50,54,74);
            case 'K' -> new Color(246,200,156);
            case 'k' -> new Color(214,160,120);
            case 'M' -> new Color(96,58,32);
            case 'G' -> new Color(255,196,40);
            case 'B' -> new Color(96,62,38);
            case 'W' -> new Color(150,100,56);
            case 'N' -> new Color(62,66,94);
            case 'n' -> new Color(80,84,110);
            case 'L' -> new Color(248,248,252);
            case 'P' -> Theme.blend(outfit,Color.WHITE,.6f);
            case 'R' -> new Color(200,90,90);
            default -> HeroCosmetics.color(ch);
        };
    }
    /** Outline pixels inside the hero take a dark tint of their neighbour; the outer edge and the face stay dark. */
    private static Color innerOutline(String[] art,int row,int col,Color outfit,Color ink) {
        char up=at(art,row-1,col), down=at(art,row+1,col), left=at(art,row,col-1), right=at(art,row,col+1);
        if(up=='.'||down=='.'||left=='.'||right=='.') return ink;
        if(isSkin(up)||isSkin(down)||isSkin(left)||isSkin(right)) return ink;
        char n=isFill(up)?up:isFill(down)?down:isFill(left)?left:isFill(right)?right:'.';
        Color near=heroColor(n,outfit,ink);
        return near==null?ink:Theme.blend(near,ink,.72f);
    }
    private static char at(String[] art,int row,int col) {
        return row<0||row>=art.length||col<0||col>=art[row].length()?'.':art[row].charAt(col);
    }
    private static boolean isFill(char ch) { return ch!='.' && ch!='O' && ch!='E'; }
    private static boolean isSkin(char ch) { return ch=='K' || ch=='k' || ch=='R'; }
    private void paintPiece(Graphics2D d, Piece p,
            double cx, double cy, double diameter,
            boolean legal, boolean opponentTarget) {
        paintPiece(d,p,cx,cy,diameter,legal,opponentTarget,1);
    }
    /** {@code grow}: the hero size from the accessibility panel, already counted in {@code diameter}. */
    private void paintPiece(Graphics2D d, Piece p,
            double cx, double cy, double diameter,
            boolean legal, boolean opponentTarget, double grow) {
        double r=diameter/2;
        if (legal || opponentTarget) {
            float pulse = pulse();
            Color glowColor = opponentTarget
                    ? new Color(255, 45, 65)
                    : new Color(70, 255, 180);

            double glowSize = 4 + pulse * 5;

            // Soft outer glow
            d.setColor(new Color(
                    glowColor.getRed(),
                    glowColor.getGreen(),
                    glowColor.getBlue(),
                    (int)(45 + pulse * 65)
            ));
            d.fill(new Ellipse2D.Double(
                cx - r - glowSize,
                cy - r - glowSize,
                diameter + glowSize * 2,
                diameter + glowSize * 2
            ));

            // Bright pulsing ring
            d.setColor(new Color(
                    glowColor.getRed(),
                    glowColor.getGreen(),
                    glowColor.getBlue(),
                    (int)(150 + pulse * 105)
            ));
            d.setStroke(new BasicStroke(
                (float)(2.0 + pulse * 2.0)
            ));

            d.draw(new Ellipse2D.Double(
                cx - r - 3,
                cy - r - 3,
                diameter + 6,
                diameter + 6
            ));
        }
        drawHero(d,p,cx,cy,diameter,grow);
        if(Accessibility.symbols()) {                          // accessibility: the player symbol on a white badge
            double badge=Math.max(diameter*.5,12)*Math.min(Accessibility.factor(Accessibility.Size.SYMBOL_SIZE),1.6);
            PlayerSymbols.badge(d,p.color(),cx+diameter*.42,cy+diameter*.36,badge);
        }
        if (legal && !opponentTarget) {         // bouncing arrow: "move me!"
            double bounce=reducedMotion() ? 0 : Math.abs(Math.sin(lifeTick*.5));
            double a=diameter*.22, ay=cy-diameter*1.02-bounce*diameter*.12;
            Path2D arrow=new Path2D.Double();
            arrow.moveTo(cx-a,ay); arrow.lineTo(cx+a,ay); arrow.lineTo(cx,ay+a*1.1); arrow.closePath();
            d.setColor(new Color(255,200,40)); d.fill(arrow);
            d.setColor(new Color(14,18,40)); d.setStroke(new BasicStroke(1.2f)); d.draw(arrow);
        }
    }
}
