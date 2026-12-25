package com.wf.combinedassault.props.flag;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a flag item places. */
public record FlagChoice(FlagImage image, FlagSize size) {
    public static final Codec<FlagChoice> CODEC = RecordCodecBuilder.create(i -> i.group(
            FlagImage.CODEC.fieldOf("image").forGetter(FlagChoice::image),
            FlagSize.CODEC.fieldOf("size").forGetter(FlagChoice::size)).apply(i, FlagChoice::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlagChoice> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);
}
