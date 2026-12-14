package com.framebound;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtelierModelTest {
    private InputStream resource(String path) {
        return Objects.requireNonNull(getClass().getResourceAsStream("/assets/framebound/"+path),path);
    }

    private JsonObject json(String path) throws IOException {
        try (var reader=new InputStreamReader(resource(path+".json"),StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    @Test void allDisplayContextsAndAtlasFilesExist() throws IOException {
        for (String item:List.of("camera","traveler_album","album_stand")) {
            var model=json("models/item/"+item);
            assertEquals(Set.of("thirdperson_righthand","thirdperson_lefthand","firstperson_righthand",
                    "firstperson_lefthand","gui","ground","fixed","head"),model.getAsJsonObject("display").keySet());
            if (item.equals("album_stand")) assertEquals("framebound:block/album_stand",model.get("parent").getAsString());
        }
        for (String path:List.of("item/camera_3d","item/traveler_album_3d","block/album_stand","entity/open_album")) {
            try (var in=new DataInputStream(resource("textures/"+path+".png"))) {
                assertEquals(0x89504e470d0a1a0aL,in.readLong());
                in.skipNBytes(8);
                assertEquals(128,in.readInt());
                assertEquals(128,in.readInt());
            }
        }
    }

    @Test void sixFacesHavePixelAlignedUvsWithUniformDensity() throws IOException {
        for (String path:List.of("item/camera","item/traveler_album","block/album_stand")) {
            var model=json("models/"+path);
            for (var element:model.getAsJsonArray("elements")) {
                var part=element.getAsJsonObject();
                double[] size=new double[3];
                for(int i=0;i<3;i++) {
                    double from=part.getAsJsonArray("from").get(i).getAsDouble();
                    double to=part.getAsJsonArray("to").get(i).getAsDouble();
                    assertTrue(from>=0 && to<=16 && to>from);
                    size[i]=to-from;
                }
                var faces=part.getAsJsonObject("faces");
                assertEquals(Set.of("north","south","east","west","up","down"),faces.keySet());
                for (String side:faces.keySet()) {
                    var face=faces.getAsJsonObject(side);
                    assertEquals("#atlas",face.get("texture").getAsString());
                    var uv=face.getAsJsonArray("uv");
                    assertEquals(4,uv.size());
                    for(var value:uv) {
                        double n=value.getAsDouble()*8;
                        assertTrue(n>=0 && n<=128 && n==Math.rint(n));
                    }
                    int x=side.equals("east") || side.equals("west") ? 2 : 0;
                    int y=side.equals("up") || side.equals("down") ? 2 : 1;
                    assertEquals(size[x],2*(uv.get(2).getAsDouble()-uv.get(0).getAsDouble()));
                    assertEquals(size[y],2*(uv.get(3).getAsDouble()-uv.get(1).getAsDouble()));
                }
            }
        }
    }

    @Test void deskSlopesTowardsReaderInEveryVariant() throws IOException {
        var variants=json("blockstates/album_stand").getAsJsonObject("variants");
        for(var entry:Map.of("south",0,"west",90,"north",180,"east",270).entrySet())
            for(boolean book:new boolean[]{false,true})
                assertEquals(entry.getValue().intValue(),variants.getAsJsonObject("facing="+entry.getKey()+
                        ",has_album="+book).get("y").getAsInt());
        boolean tray=false,stop=false;
        for(var element:json("models/block/album_stand").getAsJsonArray("elements")) {
            var part=element.getAsJsonObject();
            if(!part.has("rotation")) continue;
            var rotation=part.getAsJsonObject("rotation");
            assertEquals("x",rotation.get("axis").getAsString());
            assertTrue(Set.of(-45d,-22.5d,0d,22.5d,45d).contains(rotation.get("angle").getAsDouble()));
            if(rotation.get("angle").getAsFloat()!=com.framebound.block.AlbumStandBlock.TILT) continue;
            assertEquals(com.framebound.block.AlbumStandBlock.DESK_Y,rotation.getAsJsonArray("origin").get(1).getAsDouble());
            tray|=part.getAsJsonArray("to").get(1).getAsDouble()==com.framebound.block.AlbumStandBlock.DESK_Y;
            stop|=part.getAsJsonArray("from").get(2).getAsDouble()==13;
        }
        assertTrue(tray && stop);
    }
}
