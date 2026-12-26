package com.nuvio.tv.live;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Index only. Neither the label nor the add-on configuration ever goes into a request. */
public final class RegionalGuide<T> {
    private static final String[] MARKETS = {"US","GB","CA","AU"};
    private static final String[] FILES = {"US2","UK1","CA2","AU1"};
    private static final Pattern PREFIX = Pattern.compile(
        "^(?:\\[|\\()?([a-z]{2}|usa|gbr|can|aus|fhd|united states|united kingdom|canada|australia)(?:\\s*[:|]+|\\s+-\\s+|[)\\]])\\s*");
    private static final Pattern TAG = Pattern.compile("\\.(us|uk|gb|ca|au|fr|de|it|mx|in|es|ph|br|nz|ie)\\d?$");
    private static final Pattern CLEAN = Pattern.compile("[^\\p{L}\\p{N}+&]+");
    private static final Pattern QUALITY = Pattern.compile(
        "(?:^|\\s)(?:raw|hd|sd|fhd|uhd|hevc|h264|h265|[48]k|(?:720|1080|2160)[pi]|(?:2[45]|30|50|60|120)\\s*fps)(?=\\s|$)");
    private static final Pattern LEADING = Pattern.compile("^[^\\p{L}\\p{N}\\[+(]+");
    private static final Pattern GENERIC = Pattern.compile("tv|news|sport|sports|local|live|movies|entertainment|test|backup|channel|\\d+");
    private final Map<String,T> unique = new HashMap<>();
    private final Map<String,T> eastOnly = new HashMap<>();

    public static String feed(String market) {
        for (int i=0; i<MARKETS.length; i++) {
            if (MARKETS[i].equals(market)) return "https://epgshare01.online/epgshare01/epg_ripper_"+FILES[i]+".xml.gz";
        }
        return null;
    }

    private static String country(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "us": case "usa": case "united states": return "US";
            case "gb": case "uk": case "gbr": case "united kingdom": return "GB";
            case "ca": case "can": case "canada": return "CA";
            case "au": case "aus": case "australia": return "AU";
            default: return value.toUpperCase(Locale.ROOT);
        }
    }

    private static String cleanStart(String value) {
        return LEADING.matcher(value.toLowerCase(Locale.ROOT)).replaceFirst("");
    }

    private static String marker(String value, boolean group) {
        String text=cleanStart(value);
        for (int i=0; i<3; i++) {
            Matcher m=PREFIX.matcher(text);
            if (!m.find()) break;
            String tag=m.group(1);
            if (!tag.equals("tv") && !tag.equals("hd") && !tag.equals("fhd") && !tag.equals("sd"))
                return country(tag);
            text=cleanStart(text.substring(m.end()));
        }
        if (group) {
            int space=text.indexOf(' ');
            String first=country(space<0 ? text : text.substring(0,space));
            for (String market: MARKETS) if (market.equals(first)) return first;
        }
        return "";
    }

    /** Explicitly labelled channels never inherit an unrelated device region. */
    public static String region(String name, String group, String fallback) {
        String found=marker(name,false);
        if (!found.isEmpty()) return found;
        found=marker(group.substring(group.lastIndexOf('·')+1),true);
        return found.isEmpty() ? country(fallback) : found;
    }

    static String key(String value) {
        String text=cleanStart(Normalizer.normalize(value, Normalizer.Form.NFKC));
        for (int i=0;i<3;i++) {
            Matcher m=PREFIX.matcher(text);
            if (!m.find()) break;
            text=cleanStart(text.substring(m.end()));
        }
        text=TAG.matcher(text).replaceFirst("");
        text=CLEAN.matcher(text.replace("&"," and ")).replaceAll(" ").trim();
        text=QUALITY.matcher(text).replaceAll("").replace(" ","");
        if (text.isEmpty() || GENERIC.matcher(text).matches()) return "";
        // Preserve numbers, +1, language, affiliates and distinct East/West feeds.
        if (text.endsWith("pacific")) text=text.substring(0,text.length()-7)+"west";
        if (text.endsWith("eastern")) text=text.substring(0,text.length()-7)+"east";
        switch(text) {
            case "ae": return "aande";
            case "natgeo": return "nationalgeographic";
            case "natgeowild": return "nationalgeographicwild";
            case "foxnews": return "foxnewschannel";
            case "foxsports1": return "fs1";
            case "foxsports2": return "fs2";
            case "accnetwork": case "accn": return "accnetwork";
            default: return text;
        }
    }

    // A null value marks a collision. It must stay ambiguous even after further insertions.
    private void put(Map<String,T> map, String k, T item) {
        if (!map.containsKey(k)) map.put(k,item);
        else if (map.get(k)!=item) map.put(k,null);
    }

    private void addName(String region, String value, T item) {
        String k=key(value);
        if (k.isEmpty()) return;
        put(unique,region+"/"+k,item);
        put(unique,"*/"+k,item);
        if ("US".equals(region)) {
            if (k.endsWith("east")) put(eastOnly,k.substring(0,k.length()-4),item);
            if (k.endsWith("west")) put(eastOnly,k.substring(0,k.length()-4),null);
        }
    }

    public void add(String market, String id, String name, T item) {
        Matcher suffix=TAG.matcher(id.toLowerCase(Locale.ROOT));
        boolean tagged=suffix.find();
        String r=tagged ? country(suffix.group(1)) : marker(name,false);
        if (!market.isEmpty() && !r.isEmpty() && !r.equals(market)) return;
        if (r.isEmpty()) r=market;
        if (tagged) {
            addName(r,id,item);
            // A generic display name must not make a time-shifted feed look local.
            String idKey=key(id);
            if (idKey.endsWith("west") || idKey.endsWith("east") ||
                idKey.contains("+") || idKey.contains("alternate")) return;
        }
        addName(r,name,item);
    }

    public T find(String market,String name) {
        String k=key(name);
        if (k.isEmpty()) return null;
        if (market.isEmpty()) return unique.get("*/"+k);
        if (unique.containsKey(market+"/"+k)) return unique.get(market+"/"+k);
        if (unique.containsKey("/"+k)) return unique.get("/"+k);
        return "US".equals(market) ? eastOnly.get(k) : null;
    }

    public static boolean fresh(long savedAt,long now) {
        return savedAt > 0 && savedAt <= now && now-savedAt < 12L*60*60*1000;
    }
}
