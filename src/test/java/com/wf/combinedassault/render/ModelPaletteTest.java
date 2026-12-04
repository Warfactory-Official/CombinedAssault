package com.wf.combinedassault.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GemRender gives every glTF node (hidden ones included) and skin joint a palette slot, and refuses a model with more
 * than its vertex encoding addresses: the vehicle is then invisible. Only a client loads models, so game tests pass.
 */
class ModelPaletteTest {

    @Test
    void everyBuiltInModelFitsTheRenderersPalette() throws IOException, URISyntaxException {
        Path packs = Path.of(ModelPaletteTest.class.getResource("/combinedassault_packs/combinedassault/pack.mcmeta")
                .toURI()).getParent().getParent();
        List<String> over = new ArrayList<>();
        int[] seen = {0};
        try (Stream<Path> files = Files.walk(packs)) {
            files.filter(file -> file.toString().endsWith(".glb")).forEach(file -> {
                seen[0]++;
                int slots = slots(file);
                if (slots > BoneAttributeCodec.MAX_JOINTS) {
                    over.add(file.getFileName() + " needs " + slots);
                }
            });
        }
        assertTrue(seen[0] > 0, "no models under " + packs);
        assertTrue(over.isEmpty(), "over " + BoneAttributeCodec.MAX_JOINTS + " palette slots: " + over);
    }

    private static int slots(Path glb) {
        try {
            byte[] data = Files.readAllBytes(glb);
            int length = ByteBuffer.wrap(data, 12, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            JsonObject doc = JsonParser.parseString(new String(data, 20, length, StandardCharsets.UTF_8)).getAsJsonObject();
            int slots = doc.getAsJsonArray("nodes").size();
            if (doc.has("skins")) {
                for (JsonElement skin : doc.getAsJsonArray("skins")) {
                    slots += skin.getAsJsonObject().getAsJsonArray("joints").size();
                }
            }
            return slots;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
