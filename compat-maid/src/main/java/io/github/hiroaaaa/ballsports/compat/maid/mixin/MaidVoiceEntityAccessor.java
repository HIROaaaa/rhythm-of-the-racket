package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import net.minecraft.client.sound.EntityTrackingSoundInstance;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityTrackingSoundInstance.class)
public interface MaidVoiceEntityAccessor {
	@Accessor("entity")
	Entity ballsports$voiceEntity();
}
