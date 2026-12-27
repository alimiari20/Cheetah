package model;
import controller.*;import view.*;import javax.swing.*;import java.nio.file.*;import java.util.*;
/** Phase 2.9 (Raghad Kabiya): pause, resume, play time, completion, history and Replay verified together
 *  inside complete continuous Swing games. Scripted dice are fixtures; every move goes through GameController. */
public class ContinuousGameIntegrationTests {
 static Object field(Object o,String key,Object...x)throws Exception{var f=o.getClass().getDeclaredField(key);f.setAccessible(true);if(x.length!=0)f.set(o,x[0]);return f.get(o);}
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static void setting(Class<?> type,String name,boolean on)throws Exception{var m=type.getDeclaredMethod(name,boolean.class);m.setAccessible(true);m.invoke(null,on);}
 static class Die extends Random{int face,mul,i;public int nextInt(int bound){if(bound==100)return 0;return i++%2==0?face-1:mul;}}
 static void tick(int ms){var loop=java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();var timer=new javax.swing.Timer(ms,x->loop.exit());timer.setRepeats(false);timer.start();loop.enter();}

 static void buttons(java.awt.Container a,List<AbstractButton> b){for(var x:a.getComponents())if(x instanceof AbstractButton v&&v.isShowing()&&v.isEnabled())b.add(v);else if(x instanceof java.awt.Container z)buttons(z,b);}
 static int[] plan(GameSession g){
 var b=g.board();var p=b.path(PlayerColor.RED);int t=p.indexOf(b.path(PlayerColor.GREEN).get(1));if(t<4||t>60||b.isSafe(p.get(t)))return null;
 int q=-1;for(int i=1;i<Math.min(p.size(),105);i++){
 var a=b.cell(p.get(i)).symbol();if(!Set.of("question","surprise").contains(a))continue;
 if(i<=t+2)return null;if(q<0&&a.equals("question"))q=i;
 if(a.equals("surprise")&&q>0&&i>q+4)return new int[]{t,q,i};
 }return null;}
 static int bot;static void run(int n,int mode,boolean dark)throws Exception{
 setting(Theme.class,"applyAppearance",dark);setting(Messages.class,"apply",dark);
 var f=new GameFrame();var file=Files.createTempDirectory("continuous-game-").resolve("h.csv");var history=new HistoryRepository(file);var die=new Die();
 var e=new GameEngine(new BoardRepository());int seed=1;GameSession trial=match(e,Difficulty.values()[mode],n,0);
 final var g=trial;var targets=plan(g);System.out.println("seed "+(seed-1)+" "+Arrays.toString(targets));
 var c=new GameController(f,e,history,die);field(c,"session",g);
 ((Random)field(c,"aiRandom")).setSeed(31);
 var roles=(Map<PlayerColor,AiLevel>)field(c,"playerControls");
 var levels=List.of(AiLevel.EASY,AiLevel.MEDIUM,AiLevel.HARD,AiLevel.EASY);
 for(var p:g.players()){int i=p.color().ordinal();roles.put(p.color(),i==1&&bot>=0?levels.get(bot):AiLevel.HUMAN);ok(p.castleCount()==4);}
 f.setPlayerControls(roles);field(c,"recorder",new ReplayRecorder(g,roles));var delay=(javax.swing.Timer)field(c,"aiDelay");

 field(c,"questions",new QuestionBank(new Random(41)));var rec=field(c,"recorder");
 int[] dialogs={0,0,0};var seen=new HashSet<JDialog>();var covered=new HashSet<JDialog>();var t=new javax.swing.Timer(120,x->{for(var w:f.getOwnedWindows())if(w instanceof JDialog j&&j.isShowing()&&seen.add(j)){
 var bs=new ArrayList<AbstractButton>();buttons(j,bs);System.out.println("Dialog "+j.getTitle()+" "+bs.stream().map(AbstractButton::getText).toList());
 // The cheetah covers the question until its player is ready; the question then opens in the same window.
 var show=bs.stream().filter(v->Messages.get("SHOW QUESTION").equals(v.getText())).findFirst();
 boolean question=bs.stream().anyMatch(v->v instanceof JRadioButton);
 if(show.isPresent()||!question&&covered.contains(j)){covered.add(j);seen.remove(j);show.ifPresent(v->v.doClick(0));}
 else if(question){dialogs[0]++;bs.stream().filter(v->v instanceof JRadioButton).findFirst().get().doClick(0);var btn=bs.get(bs.size()-1);btn.doClick(0);System.out.println("feedback "+btn.getText());btn.doClick(0);}
 else if(bs.size()==4&&g.phase()==GameSession.Phase.FINISHED){dialogs[2]++;j.dispose();}
 else{dialogs[1]++;bs.get(bs.size()-1).doClick(0);}
 }});
 try{
 int[] fires={0};ok(delay.getInitialDelay()==550);delay.addActionListener(event->fires[0]++);f.showGame();f.render(g,false);f.setVisible(true);t.start();
 f.setPaused(true);ok(g.clockPaused());var frozen=g.playTime(java.time.Instant.now());tick(1450);
 long delta=g.playTime(java.time.Instant.now()).minus(frozen).toMillis();System.out.println("delta "+delta);ok(Math.abs(delta)<=1);f.setPaused(false);ok(!g.clockPaused());
 System.out.println("pause ok "+frozen);

 int red=0,green=0,expected=0;
 for(int act=0;g.phase()!=GameSession.Phase.FINISHED&&act<1100;act++){
 while(f.isCapturePlaying())tick(25);
 var p=g.current();boolean r=p.color()==PlayerColor.RED;var ph=g.phase();boolean ai=p.color()==PlayerColor.GREEN&&bot>=0;
 var on=p.pieces().stream().filter(v->v.state()!=Piece.State.CASTLE&&v.state()!=Piece.State.FINISHED).findFirst();
 if(ph==GameSession.Phase.ROLL){
 die.i=0;die.mul=1;die.face=1;
 if(p.color()==PlayerColor.GREEN){if(++green==1)die.face=6;else if(green>2&&mode>0)die.mul=0;}
 else if(!r&&g.ranking().isEmpty()){die.face=1;}else if(r&&++red<=2||on.isEmpty())die.face=6;
 else if(!r||red>3){
 int pos=on.get().pathIndex();var path=g.board().path(p.color());
 int dest=path.size()-1;
 if(mode>0){
 if(r)dest=g.players().get(1).castleCount()<4?targets[0]:dialogs[0]==0?targets[1]:targets[2];
 else for(int j=pos+1;j<path.size();j++)if(g.board().cell(path.get(j)).symbol().equals("surprise")){dest=j;break;}
 }
 if(dest<=pos)throw new Error("miss "+pos+" "+dest);
 outer:for(int m=mode==0||on.get().state()==Piece.State.HOME?1:mode==1?2:5;m>=1;m--)for(int h=(mode==0&&g.consecutiveSixes()<2?6:5);h>=1;h--){
 int j=pos+m*h;if(j>dest||j<dest&&Set.of("question","surprise").contains(g.board().cell(path.get(j)).symbol()))continue;
 die.face=h;die.mul=m;break outer;}
 }
 System.out.println(p.color()+" "+die.face+"x"+die.mul);}
 if(ai){
 var legal=Set.copyOf(g.legalPieceIds());var pre=p.pieces().stream().map(Piece::pathIndex).toList();
 long until=System.nanoTime()+15000000000L;
 while(expected==fires[0]&&System.nanoTime()<until)tick(20);
 ok(++expected==fires[0]);
 if(ph!=GameSession.Phase.ROLL){int changes=0;for(int z=0;z<4;z++)if(pre.get(z)!=p.pieces().get(z).pathIndex()){changes++;ok(legal.contains(p.pieces().get(z).id()));}ok(changes==(legal.isEmpty()?0:1));}
 }else if(ph==GameSession.Phase.ROLL)c.roll();else if(g.legalPieceIds().isEmpty())c.pass();else{
 var id=r&&red==2?"red-1":on.isPresent()?on.get().id():g.legalPieceIds().iterator().next();if(!g.legalPieceIds().contains(id))id=g.legalPieceIds().iterator().next();ok(g.legalPieceIds().contains(id));c.selectPiece(id);}
 System.out.println(g.phase()+" "+g.status());if(g.phase()==ph)throw new Error("stall");
 }
 ok(fires[0]==expected&&!delay.isRunning());System.out.println("AI="+expected);
 ok(g.phase()==GameSession.Phase.FINISHED&&(mode==0||dialogs[0]>0&&dialogs[1]>0)&&dialogs[2]==1&&history.readEntries().size()==1);
 var r=new ReplayRepository(history).load(history.readEntries().get(0)).orElseThrow();
 ok(r.project(r.frames().size()-1).ranking().equals(g.ranking()));
 var orig=(List<Replay.Frame>)field(rec,"frames");System.out.println("archive "+file+" "+orig.size()+" "+r.frames().size());
 System.out.println("equal="+orig.equals(r.frames())+" blocks="+orig.stream().filter(x->!x.doubleBlocks().isEmpty()).count()+" captures="+orig.stream().filter(x->x.motions().stream().anyMatch(Replay.Motion::captured)).count());ok(orig.equals(r.frames()));ok(orig.stream().anyMatch(x->!x.doubleBlocks().isEmpty()));if(mode>0&&n==2)ok(orig.stream().anyMatch(x->x.motions().stream().anyMatch(Replay.Motion::captured)));
 if(mode>0)ok(orig.stream().anyMatch(x->x.answer()!=null)&&orig.stream().anyMatch(x->x.surprise()!=null));
 var seconds=g.playTime(java.time.Instant.now()).getSeconds();
 System.out.println("seconds="+seconds+" saved="+history.readEntries().get(0).seconds()+" ai="+delay.isRunning());
 ok(seconds==history.readEntries().get(0).seconds()&&!delay.isRunning());
 var done=state(g);int count=fires[0];tick(1200);ok(done.equals(state(g))&&count==fires[0]&&dialogs[2]==1);
 if(true){f.showReplay(r);var page=field(f,"replayPage");var timer=(javax.swing.Timer)field(page,"timer");((JComboBox)field(page,"speed")).setSelectedIndex(3);
 var track=(JSlider)field(page,"timeline");var observed=new LinkedHashSet<Integer>();observed.add(track.getValue());track.addChangeListener(ev->observed.add(track.getValue()));
 ((JButton)field(page,"play")).doClick(0);ok(timer.isRunning());long stop=System.nanoTime()+15000000000L;while((int)field(page,"index")==0&&System.nanoTime()<stop)tick(50);
 ((JButton)field(page,"pause")).doClick(0);int index=(int)field(page,"index");ok(index>0&&!timer.isRunning());tick(400);ok((int)field(page,"index")==index);
 ((JButton)field(page,"play")).doClick(0);long until=System.nanoTime()+900000000000L;
 while((int)field(page,"index")<orig.size()-1&&System.nanoTime()<until)tick(60);
 System.out.println("end "+field(page,"index")+" visited="+observed.size());ok(observed.size()==orig.size());ok((int)field(page,"index")==orig.size()-1&&!timer.isRunning());tick(500);ok((int)field(page,"index")==orig.size()-1);
 c.showMenu();ok(!timer.isRunning()&&field(f,"currentScreen").equals("MENU"));
 }ok(fires[0]==expected);System.out.println("PASS "+n+" "+roles+" dark="+dark+" actions="+Arrays.toString(dialogs)+" events="+r.frames().size()+" ranking="+g.ranking());
 }finally{t.stop();delay.stop();f.dispose();}
 }
 static GameSession match(GameEngine engine,Difficulty level,int count,int seed){
  var colors=List.of(PlayerColor.RED,PlayerColor.GREEN,PlayerColor.YELLOW,PlayerColor.BLUE).subList(0,count);
  return engine.startNewGame(level,colors.stream().map(PlayerColor::label).toList(),0,colors,new Random(seed));
 }
 static List<?> state(GameSession g){
  return List.of(g.status(),g.phase(),g.currentIndex(),g.turn(),g.consecutiveSixes(),g.pendingExtraRolls(),g.isUltraNextRoll(),
   g.isSurpriseRollInProgress(),List.copyOf(g.ranking()),Set.copyOf(g.legalPieceIds()),List.copyOf(g.events()),
   Optional.ofNullable(g.dice()),Optional.ofNullable(g.finished()),g.temporaryEffectDepth(),
   g.players().stream().map(p->g.hasSkippedTurn(p.color())).toList(),
   g.players().stream().flatMap(p->p.pieces().stream()).map(p->List.of(p.id(),p.state(),p.pathIndex())).toList());
 }
 /** Two complete human games from the castles: Medium in English and light mode, Hard in Hebrew and dark mode.
  *  Each game is paused for 1.45 s, resumed, finished, saved to history and replayed to its last event. */
 public static void main(String[] x){
  try{
   bot=-1;
   for(int[] config:new int[][]{{1,0},{2,1}}){
    SwingUtilities.invokeAndWait(()->{try{Theme.install();run(2,config[0],config[1]==1);}catch(Exception e){throw new RuntimeException(e);}});
   }
   SwingUtilities.invokeAndWait(()->{try{setting(Theme.class,"applyAppearance",false);setting(Messages.class,"apply",false);}catch(Exception e){throw new RuntimeException(e);}});
   System.out.println("Continuous game integration cases passed: 2");
  }catch(Throwable e){e.printStackTrace();System.exit(1);}
  System.exit(0);
 }
}
