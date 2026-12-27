package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/** Sample colours (0xRRGGBB) of a display's paint. */
@OnlyIn(Dist.CLIENT)
public final class PaintColours {

    /** Unpainted (factory) sheet. */
    private static final int[] FACTORY = {0x7C7A5E};
    private static final int GRID = 8;

    private static final Map<ResourceLocation, int[]> CACHE = new HashMap<>();

    private PaintColours() {
    }

    static void clear() {
        CACHE.clear();
    }

    public static int[] of(ResourceLocation displayId) {
        return ClientAssetsManager.INSTANCE.getVehicleDisplay(displayId)
                .map(display -> display.getPaint())
                .map(VehiclePaints.INSTANCE::getData)
                .map(PaintColours::of)
                .orElse(FACTORY);
    }

    private static int[] of(VehiclePaints.Pojo paint) {
        return paint.texture != null ? CACHE.computeIfAbsent(paint.texture, PaintColours::sample)
                : paint.color != null ? new int[]{paint.rgb()} : FACTORY;
    }

    private static int[] sample(ResourceLocation texture) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(texture); NativeImage image = NativeImage.read(in)) {
            int[] out = new int[GRID * GRID];
            for (int i = 0; i < out.length; i++) {
                int abgr = image.getPixelRGBA((2 * (i % GRID) + 1) * image.getWidth() / (2 * GRID), (2 * (i / GRID) + 1) * image.getHeight() / (2 * GRID));
                out[i] = FastColor.ABGR32.red(abgr) << 16 | FastColor.ABGR32.green(abgr) << 8 | FastColor.ABGR32.blue(abgr);
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(texture.toString(), e);
        }
    }
}
