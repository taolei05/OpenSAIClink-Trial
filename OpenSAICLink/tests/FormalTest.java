package org.opensaiclink.trial;
import java.util.*;
public final class FormalTest {
 static int checks;static void check(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
 static void rejects(Runnable r,String msg){try{r.run();throw new AssertionError(msg);}catch(IllegalArgumentException expected){checks++;}}
 static void presentation(){
  HomeLayout empty=HomeLayout.defaults();
  check(empty.size()==0,"new layout has no categories or preset applications");
  for(int total=0;total<=64;total++){
   HomeLayout layout=empty;
   for(int i=0;i<total;i++)layout=layout.with(layout.size(),"com.example.app"+i);
   String before=layout.encode();int[] visible=layout.visibleEditableCells();
   check(visible.length==total+1,"one add entry remains after every application count, including more than eight");
   for(int i=0;i<visible.length;i++)check(visible[i]==i,"configured order followed by the reusable add entry");
   check(layout.get(visible[visible.length-1]).isEmpty(),"the last entry always adds an application");
   check(HomeLayout.decode(layout.encode()).equals(layout),"all pages survive saving and reloading");
   check(before.equals(layout.encode()),"presenting applications never changes configuration");
   if(total>0){
    HomeLayout removed=layout.with(0,"");check(removed.size()==total-1,"removal compacts the application list");
    HomeLayout moved=layout.move(0,total);check(moved.get(total-1).equals(layout.get(0)),"applications can move across page boundaries");
   }
  }
  HomeLayout legacy=HomeLayout.decode("com.example.first||com.example.music|||#all|com.example.last||");
  check(legacy.size()==3&&legacy.get(0).equals("com.example.first")&&legacy.get(1).equals("com.example.music")&&legacy.get(2).equals("com.example.last"),"legacy nine-cell configurations preserve selected apps in order");
  HomeLayout available=legacy.available(pkg->!pkg.equals("com.example.music"));
  HomeLayout batch=available.addAll(Arrays.asList("com.example.first","com.example.new1","com.example.new2","com.example.new1"));
  check(batch.size()==4&&batch.get(2).equals("com.example.new1")&&batch.get(3).equals("com.example.new2"),"batch add keeps selection order without duplicate shortcuts");
  check(available.size()==2,"batch add leaves the previous layout unchanged");
  check(batch.addAll(Collections.emptyList()).equals(batch),"empty selection keeps the layout unchanged");
  rejects(()->batch.addAll(Arrays.asList("bad package")),"batch addition validates package names");
  check(available.size()==2&&available.get(1).equals("com.example.last"),"unavailable applications are omitted without category placeholders");
  check(legacy.size()==3,"filtering installed applications does not mutate the saved layout");
  rejects(()->empty.with(-1,"com.example.other"),"the fixed all-apps dock cannot become an application");
  rejects(()->HomeLayout.decode("apps2:bad package"),"invalid package names are rejected");
 }
 public static void main(String[] args){
  presentation();
  check(Arrays.equals(WallpaperGeometry.bounded(4000,2000),new int[]{2560,1280}),"large landscape wallpaper is decoded within the memory bound");
  check(Arrays.equals(WallpaperGeometry.bounded(1000,3000),new int[]{853,2560}),"portrait wallpaper keeps its proportions");
  check(Arrays.equals(WallpaperGeometry.bounded(800,480),new int[]{800,480}),"small wallpaper is not enlarged when saved");
  check(Arrays.equals(WallpaperGeometry.bounded(1,100000),new int[]{1,2560}),"extreme aspect ratios never create a zero-width bitmap");
  float[] crop=WallpaperGeometry.crop(800,600,1200,480);
  check(crop[0]==1.5f&&crop[1]==0&&crop[2]==-210,"wallpaper fills a wide display by centered cropping without stretching");
  rejects(()->WallpaperGeometry.bounded(0,100),"invalid image dimensions are rejected");
  Map<String,Object> old=new HashMap<>();old.put("car_shortcut_package","com.autonavi.amapauto");for(int i=1;i<=3;i++)old.put("car_shortcut_package_"+i,"com.example.app"+i);old.put("fill_display",true);
  HomeLayout migrated=HomeLayout.initial(0,"",old);check(migrated.get(0).equals("com.autonavi.amapauto"),"legacy favorite remains first");for(int i=1;i<=3;i++)check(migrated.get(i).equals("com.example.app"+i),"legacy application order is preserved");check(old.get("fill_display").equals(true),"legacy preferences untouched");
  HomeLayout edited=migrated.with(0,"com.example.navigation").move(0,migrated.size()-1);check(HomeLayout.initial(2,edited.encode(),old).equals(edited),"migration never overwrites a saved custom layout");check(HomeLayout.decode(edited.encode()).equals(edited),"serialization round trip includes every application");check(edited.get(HomeLayout.ALL).equals("#all"),"all-apps remains in the dock");check(edited.get(edited.size()-1).equals("com.example.navigation"),"move reaches last application");check(!migrated.equals(edited),"draft editing leaves original immutable");rejects(()->edited.with(HomeLayout.ALL,"com.example.other"),"fixed dock cannot change");rejects(()->edited.move(HomeLayout.ALL,0),"fixed dock cannot drag");rejects(()->HomeLayout.decode("broken"),"corrupt saved config detected");
  for(int from=0;from<migrated.size();from++)for(int to=0;to<migrated.size();to++){HomeLayout moved=migrated.move(from,to);check(moved.get(to).equals(migrated.get(from)),"move correct");check(moved.get(HomeLayout.ALL).equals("#all"),"fixed dock protected");}
  SessionState s=new SessionState();check(!s.authorize(),"no connection cannot share");s.touch(true);check(s.connect(),"connect accepted");check(!s.connect(),"duplicate connect rejected");s.usb();check(!s.snapshot().canStart(),"USB alone is not handshake");s.configured();check(s.snapshot().canStart(),"connected and authorized ready");check(s.authorize(),"authorize once");check(!s.authorize(),"duplicate prompt rejected");s.cancelAuthorization();check(s.snapshot().canStart(),"cancel returns to ready");s.authorize();s.touch(false);check(!s.start(),"service loss between prompt and capture blocked");s.cancelAuthorization();s.touch(true);s.authorize();check(s.start(),"capture begins once");check(!s.start(),"duplicate start rejected");s.streaming();check(s.snapshot().projecting(),"streaming snapshot");s.pause(true);check(s.snapshot().stage==SessionState.Stage.PAUSED,"HU pause visible");s.pause(false);check(s.stop(),"stop starts cleanup");check(!s.stop(),"repeated stop idempotent");check(!s.connect(),"no reconnect while closing");s.ended(SessionState.Stage.DISCONNECTED,"USB detached");check(!s.snapshot().usb&&!s.snapshot().configured,"disconnect resets connection");check(s.connect(),"reconnect after cleanup allowed");s.stop();s.configured();check(s.snapshot().stage==SessionState.Stage.STOPPING,"late config cannot resurrect closing session");s.ended(SessionState.Stage.ERROR,"timeout");check(!s.start(),"stale capture cannot restart failed session");
  class Migration implements ConfigurationLogic.Migration {int version,writes;boolean backed,backupFail,installFail;String layout;public int version(){return version;}public Map<String,?> oldValues(){return old;}public boolean hasBackup(){return backed;}public boolean backup(){if(backupFail)return false;backed=true;return true;}public boolean install(String value){check(backed,"backup precedes migration commit");writes++;if(installFail)return false;layout=value;version=1;return true;}}
  Migration m=new Migration();m.backupFail=true;try{ConfigurationLogic.migrate(m);throw new AssertionError("backup failure must abort");}catch(IllegalStateException expected){check(m.writes==0 && m.version==0,"failed backup leaves old data untouched");}m.backupFail=false;m.installFail=true;try{ConfigurationLogic.migrate(m);throw new AssertionError("failed commit must abort");}catch(IllegalStateException expected){check(m.version==0,"failed install remains retryable");}m.installFail=false;ConfigurationLogic.migrate(m);check(m.version==1 && HomeLayout.decode(m.layout).equals(migrated),"retry migrates original settings");int writes=m.writes;ConfigurationLogic.migrate(m);check(m.writes==writes,"completed migration idempotent");
  class Recording implements ConfigurationLogic.Recording {boolean flag,fail;public boolean armed(){return flag;}public boolean disarm(){if(fail)return false;flag=false;return true;}}
  Recording recording=new Recording();check(!ConfigurationLogic.claim(recording),"recording off by default");recording.flag=true;recording.fail=true;check(!ConfigurationLogic.claim(recording),"failed disarm cannot start video recording");recording.fail=false;check(ConfigurationLogic.claim(recording),"explicit next session records");check(!ConfigurationLogic.claim(recording),"next session does not record again");
  System.out.println("PASS "+checks+" formal layout/migration/session assertions");
 }
}
