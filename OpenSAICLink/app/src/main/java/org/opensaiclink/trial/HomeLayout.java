package org.opensaiclink.trial;

import java.util.*;
import java.util.function.Predicate;

/** Ordered application shortcuts, independent of their page or former fixed slot. */
public final class HomeLayout {
    public static final int ALL=-1;
    public static final int PAGE_SIZE=8;
    private final List<String> apps;

    public HomeLayout(String[] packages){
        List<String> values=new ArrayList<>();
        for(String pkg:packages){
            if(pkg==null||!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                throw new IllegalArgumentException("Invalid package");
            values.add(pkg);
        }
        apps=Collections.unmodifiableList(values);
    }
    public static HomeLayout defaults(){return new HomeLayout(new String[0]);}
    public int size(){return apps.size();}
    public String get(int index){
        if(index==ALL)return "#all";
        return index==apps.size()?"":apps.get(index);
    }
    public int[] visibleEditableCells(){
        int[] cells=new int[apps.size()+1];
        for(int i=0;i<cells.length;i++)cells[i]=i;
        return cells;
    }
    public HomeLayout with(int index,String pkg){
        if(index<0||index>apps.size())throw new IllegalArgumentException("Application index");
        List<String> next=new ArrayList<>(apps);
        if(index==next.size()){
            if(!pkg.isEmpty())next.add(pkg);
        }else if(pkg.isEmpty())next.remove(index);
        else next.set(index,pkg);
        return new HomeLayout(next.toArray(new String[0]));
    }
    public HomeLayout move(int from,int to){
        if(from<0||from>=apps.size()||to<0||to>apps.size())throw new IllegalArgumentException("Application index");
        List<String> next=new ArrayList<>(apps);
        String value=next.remove(from);
        next.add(Math.min(to,next.size()),value);
        return new HomeLayout(next.toArray(new String[0]));
    }
    public HomeLayout available(Predicate<String> installed){
        return new HomeLayout(apps.stream().filter(installed).toArray(String[]::new));
    }
    public HomeLayout addAll(Collection<String> packages){
        List<String> next=new ArrayList<>(apps);
        for(String pkg:packages)if(!next.contains(pkg))next.add(pkg);
        return new HomeLayout(next.toArray(new String[0]));
    }
    public String encode(){return "apps2:"+String.join("|",apps);}
    public static HomeLayout decode(String saved){
        if(saved.startsWith("apps2:")){
            String value=saved.substring(6);
            return value.isEmpty()?defaults():new HomeLayout(value.split("\\|",-1));
        }
        String[] legacy=saved.split("\\|",-1);
        if(legacy.length!=9||!"#all".equals(legacy[5]))throw new IllegalArgumentException("Invalid saved layout");
        List<String> values=new ArrayList<>();
        for(int i=0;i<legacy.length;i++)if(i!=5&&!legacy[i].isEmpty())values.add(legacy[i]);
        return new HomeLayout(values.toArray(new String[0]));
    }
    public static HomeLayout migrate(Map<String,?> old){
        List<String> values=new ArrayList<>();
        for(String key:new String[]{"car_shortcut_package","car_shortcut_package_1","car_shortcut_package_2","car_shortcut_package_3"}){
            Object value=old.get(key);
            if(value instanceof String&&!((String)value).isEmpty())values.add((String)value);
        }
        return new HomeLayout(values.toArray(new String[0]));
    }
    public static HomeLayout initial(int version,String saved,Map<String,?> old){
        return version>=1?decode(saved):migrate(old);
    }
    @Override public boolean equals(Object other){return other instanceof HomeLayout&&apps.equals(((HomeLayout)other).apps);}
    @Override public int hashCode(){return apps.hashCode();}
}
