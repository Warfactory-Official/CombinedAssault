package com.wf.combinedassault.props.flag.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.flag.FlagImage;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.wflib.compat.api.WarforgeCompat;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.PngInfo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.TreeMap;

/** Every {@code textures/flag/**.png} of every namespace, and WarForge's own flag textures. */
public final class FlagImages implements ResourceManagerReloadListener {
    private static final FileToIdConverter FILES = new FileToIdConverter("textures/flag", ".png");
    private static final Flag BLANK = new Flag(FILES.idToFile(FlagItem.WHITE), 1.5f);

    private static Map<ResourceLocation, Flag> flags = Map.of();

    public record Flag(ResourceLocation texture, float aspect) {
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<ResourceLocation, Flag> found = new TreeMap<>();
        FILES.listMatchingResources(manager).forEach((file, resource) -> {
            try (InputStream in = resource.open()) {
                PngInfo png = PngInfo.fromStream(in);
                found.put(FILES.fileToId(file), new Flag(file, png.width() / (float) png.height()));
            } catch (IOException e) {
                CombinedAssault.LOGGER.error("Flag picture {} from {}", file, resource.sourcePackId(), e);
            }
        });
        flags = found;
    }

    public static Map<ResourceLocation, Flag> all() {
        return flags;
    }

    /** @param factionFlag WarForge flag id, read for a faction image only */
    public static ResourceLocation texture(FlagImage image, String factionFlag) {
        if (image instanceof FlagImage.Resource resource) {
            return flags.getOrDefault(resource.id(), BLANK).texture;
        }
        ResourceLocation texture = Warforge.texture(factionFlag);
        return texture == null ? BLANK.texture : texture;
    }

    public static float aspect(FlagImage image, String factionFlag) {
        if (image instanceof FlagImage.Resource resource) {
            return flags.getOrDefault(resource.id(), BLANK).aspect;
        }
        return Warforge.aspect(factionFlag);
    }

    /** TODO: reflection until WarForge has a client API for flag textures. */
    private static final class Warforge {
        @Nullable
        private static final MethodHandle TEXTURE;
        @Nullable
        private static final MethodHandle DIMENSIONS;

        static {
            MethodHandle texture = null;
            MethodHandle dimensions = null;
            if (WarforgeCompat.isActive()) {
                try {
                    Class<?> registry = Class.forName("com.flansmod.warforge.client.ClientFlagRegistry");
                    var lookup = MethodHandles.publicLookup();
                    dimensions = lookup.unreflect(registry.getMethod("getFlagDimensions", String.class));
                    texture = lookup.unreflect(registry.getMethod("getFlagTexture", String.class));
                } catch (ReflectiveOperationException e) {
                    CombinedAssault.LOGGER.error("WarForge without readable flag textures: plain cloth instead", e);
                }
            }
            TEXTURE = texture;
            DIMENSIONS = dimensions;
        }

        @Nullable
        static ResourceLocation texture(String flag) {
            try {
                return TEXTURE == null ? null : (ResourceLocation) TEXTURE.invokeExact(flag);
            } catch (Throwable e) {
                throw new IllegalStateException("WarForge flag texture " + flag, e);
            }
        }

        static float aspect(String flag) {
            try {
                int[] size = DIMENSIONS == null ? null : (int[]) DIMENSIONS.invokeExact(flag);
                return size == null ? BLANK.aspect : size[0] / (float) size[1];
            } catch (Throwable e) {
                throw new IllegalStateException("WarForge flag size " + flag, e);
            }
        }
    }
}
