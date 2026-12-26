package com.nuvio.tv.live;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public final class RegionalGuideCheck {
    private static int checks;
    private static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected,actual))
            throw new AssertionError("Check "+checks+" expected "+expected+" got "+actual);
    }
    public static void main(String[] args) throws Exception {
        List<String> ids = args.length > 0 ? Files.readAllLines(Path.of(args[0])) :
            List.of("A.and.E.HD.East.us2","ACC.Network.us2","ESPN.HD.us2","ESPN2.HD.us2",
                    "ESPN2.(Alternate).us2","Fox.News.Channel.HD.us2","National.Geographic.HD.us2",
                    "HBO.East.us2","HBO.West.us2","FS1.HD.us2","TNT.HD.(Pacific).us2",
                    "TNT.HD.us2","CNN.HD.us2","NFL.Network.HD.us2","NBA.TV.HD.us2","USA.Network.HD.us2");
        RegionalGuide<String> index = new RegionalGuide<>();
        int count=0;
        for (String id:ids) if (id.endsWith(".us2")) {
            index.add("US",id,id,id);
            count++;
        }
        eq("US",RegionalGuide.region("📺 TV: A&E RAW","PenguPlay · US | TV city RAW 60fps","GB"));
        eq("US",RegionalGuide.region("US: ACC NETWORK","PenguPlay · UK TV","GB"));
        eq("GB",RegionalGuide.region("TV: BBC One","PenguPlay · UK | TV","US"));
        eq("AU",RegionalGuide.region("TV: ABC","TV","AU"));
        eq("CA",RegionalGuide.region("[CA] TSN","TV","US"));
        eq("DE",RegionalGuide.region("DE | Sport","US TV","US"));
        eq(null,RegionalGuide.feed("DE"));
        eq(null,RegionalGuide.feed("US?x=1"));
        eq("A.and.E.HD.East.us2",index.find("US","📺 US: A&E RAW"));
        eq("ACC.Network.us2",index.find("US","TV: ACC NETWORK FHD/60fps"));
        eq("ESPN.HD.us2",index.find("US","🇺🇸 USA | ESPN [1080p] 60 FPS"));
        eq("ESPN2.HD.us2",index.find("US","📺 US: ESPN 2 HD/RAW"));
        eq("Fox.News.Channel.HD.us2",index.find("US","US: FOX NEWS"));
        eq("National.Geographic.HD.us2",index.find("US","TV: Nat Geo"));
        eq("FS1.HD.us2",index.find("US","US: Fox Sports 1"));
        eq("TNT.HD.(Pacific).us2",index.find("US","US: TNT WEST HD"));
        eq("TNT.HD.us2",index.find("US","US: TNT UHD"));
        eq("CNN.HD.us2",index.find("US","US: CNN 4K"));
        eq("NFL.Network.HD.us2",index.find("US","US: NFL Network HD"));
        eq("NBA.TV.HD.us2",index.find("US","US: NBA TV"));
        eq("USA.Network.HD.us2",index.find("US","US: USA Network"));
        eq(null,index.find("US","ESPN +1 HD"));
        eq(null,index.find("US","ABC7 Chicago"));
        eq(null,index.find("US","HBO"));
        eq("HBO.East.us2",index.find("US","HBO EAST"));
        eq(null,index.find("GB","ESPN"));
        eq(null,index.find("US","📺 US: ENTERTAINMENT HD/RAW 60fps"));
        eq(null,index.find("US","20/20 RAW"));
        index.add("US","one","Duplicate HD","1");
        index.add("US","two","Duplicate","2");
        index.add("US","three","Duplicate","3");
        eq(null,index.find("US","Duplicate FHD"));
        index.add("US","Only.West.us2","Only","west");
        eq(null,index.find("US","Only"));
        index.add("US","Other.ca2","Other","foreign");
        eq(null,index.find("US","Other"));
        eq(true,RegionalGuide.fresh(1,43_200_000));
        eq(false,RegionalGuide.fresh(1,43_200_001));
        eq(false,RegionalGuide.fresh(0,1));
        eq(false,RegionalGuide.fresh(10,9));
        System.out.println(checks+" assertions passed using "+count+" station IDs");
        for(int i=0;i<1140;i++) {
            String expected=i%2==0?"ESPN.HD.us2":"ESPN2.HD.us2";
            eq(expected,index.find("US",i%2==0?"US: ESPN HD":"US: ESPN2 RAW"));
        }
        System.out.println("1140 synthetic lookups passed");
    }
}
