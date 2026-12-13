package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Projects the block-entity sign skin onto a board for clients without the mod renderer. */
final class PlacedSign {
    static String model(JarCache jars, String id, String fallback, Map<String, byte[]> entries) throws IOException {
        String[] parts = id.split(":", 2);
        String path = parts[1];
        boolean hanging = path.endsWith("_hanging_sign");
        boolean wall = path.endsWith("_wall_sign") || path.endsWith("_wall_hanging_sign");
        String wood = path.replaceFirst("(?:_wall)?(?:_hanging)?_sign$", "");
        String skin = (hanging ? "hanging/" : "") + wood;
        byte[] pixels = jars.read("assets/" + parts[0] + "/textures/entity/signs/" + skin + ".png");
        if (pixels == null) return fallback;
        String texture = "block/signs/" + parts[0] + "/" + skin;
        entries.putIfAbsent("assets/c-imagine/textures/" + texture + ".png", pixels);
        JsonArray boxes = new JsonArray();
        if (hanging) {
            box(boxes, 1, 0, 7, 15, 10, 9, .5, 7, 4, 12);
            for (int x : new int[]{3, 12}) box(boxes, x, 10, 7.5, x+1, 16, 8.5, 0, 3, .75, 6);
            if (wall) box(boxes, 0, 14, 6, 16, 16, 10, 1, 2, 5, 3);
        } else {
            int z = wall ? 14 : 7;
            box(boxes, 0, wall ? 4 : 8, z, 16, wall ? 12 : 16, z+2, .5, 1, 6.5, 7);
            if (!wall) box(boxes, 7, 0, 7, 9, 8, 9, .5, 8, 1, 15);
        }
        JsonObject model = new JsonObject(), textures = new JsonObject();
        textures.addProperty("skin", "c-imagine:" + texture); textures.addProperty("particle", "#skin");
        model.add("textures", textures); model.add("elements", boxes); model.addProperty("render_type", "minecraft:cutout");
        String key = "block/signs/" + parts[0] + "/" + path;
        entries.put("assets/c-imagine/models/" + key + ".json", model.toString().getBytes(StandardCharsets.UTF_8));
        return "c-imagine:" + key;
    }

    private static JsonArray vector(double... numbers) {
        JsonArray result = new JsonArray();
        for (double n : numbers) result.add(n);
        return result;
    }

    private static void box(JsonArray boxes, double x, double y, double z, double x2, double y2, double z2,
                            double u, double v, double u2, double v2) {
        JsonObject element = new JsonObject(), faces = new JsonObject(), face = new JsonObject();
        element.add("from", vector(x,y,z)); element.add("to", vector(x2,y2,z2));
        face.addProperty("texture", "#skin"); face.add("uv", vector(u,v,u2,v2));
        for (String dir : List.of("north","south","east","west","up","down")) faces.add(dir, face);
        element.add("faces", faces); boxes.add(element);
    }
}
