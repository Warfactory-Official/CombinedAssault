package com.wf.combinedassault.props.flag.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.flag.FlagImage;
import com.wf.combinedassault.props.flag.FlagItem;
import com.wf.wflib.compat.api.WarforgeCompat;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Every {@code textures/flag/**.png} of every namespace, and WarForge's own flag textures. */
public final class FlagImages implements ResourceManagerReloadListener {
    private static final FileToIdConverter FILES = new FileToIdConverter("textures/flag", ".png");
    private static final Flag BLANK = new Flag(FILES.idToFile(FlagItem.WHITE), null);

    private static final String COUNTRY = "country/";

    private static Map<ResourceLocation, Flag> flags = Map.of();
    /** Bundled country -> WarForge flag id. */
    private static Map<ResourceLocation, String> countries = Map.of();

    public static final class Flag {
        private static final float PLAIN = 1.5f;

        private final ResourceLocation texture;
        @Nullable
        private Resource unread;
        private float aspect = PLAIN;

        private Flag(ResourceLocation texture, @Nullable Resource unread) {
            this.texture = texture;
            this.unread = unread;
        }

        /** Full decode: jar pictures are WebP under a .png name, PngInfo refuses them. */
        private float aspect() {
            if (unread != null) {
                try (InputStream in = unread.open(); NativeImage image = NativeImage.read(in)) {
                    aspect = image.getWidth() / (float) image.getHeight();
                } catch (IOException e) {
                    CombinedAssault.LOGGER.error("Flag picture {} from {}", texture, unread.sourcePackId(), e);
                }
                unread = null;
            }
            return aspect;
        }
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<ResourceLocation, Flag> found = new TreeMap<>();
        FILES.listMatchingResources(manager)
                .forEach((file, resource) -> found.put(FILES.fileToId(file), new Flag(file, resource)));
        flags = found;
        countries = found.keySet().stream()
                .filter(id -> id.getNamespace().equals(CombinedAssault.MOD_ID) && id.getPath().startsWith(COUNTRY))
                .collect(Collectors.toMap(id -> id, id -> "custom:" + id.getPath().substring(COUNTRY.length())));
    }

    public static Map<ResourceLocation, Flag> all() {
        return flags;
    }

    /** @param factionFlag WarForge flag id, read for a faction image only */
    public static ResourceLocation texture(FlagImage image, String factionFlag) {
        ResourceLocation texture = Warforge.texture(warforgeFlag(image, factionFlag));
        return texture != null ? texture : own(image).texture;
    }

    public static float aspect(FlagImage image, String factionFlag) {
        int[] size = Warforge.size(warforgeFlag(image, factionFlag));
        return size != null ? size[0] / (float) size[1] : own(image).aspect();
    }

    private static Flag own(FlagImage image) {
        return image instanceof FlagImage.Resource resource ? flags.getOrDefault(resource.id(), BLANK) : BLANK;
    }

    /** Countries: WarForge's already loaded copy (server overrides included) wins over the bundled picture. */
    private static String warforgeFlag(FlagImage image, String factionFlag) {
        return image instanceof FlagImage.Resource resource ? countries.getOrDefault(resource.id(), "") : factionFlag;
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

        @Nullable
        static int[] size(String flag) {
            try {
                return DIMENSIONS == null ? null : (int[]) DIMENSIONS.invokeExact(flag);
            } catch (Throwable e) {
                throw new IllegalStateException("WarForge flag size " + flag, e);
            }
        }
    }
}
