package com.noob.mobsmod.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreeperEntity.class)
public abstract class CreeperMixin extends HostileEntity {

    protected CreeperMixin(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void explodirFragmentosDeSlime(CallbackInfo ci) {
        // Cancela a explosão normal que quebra blocos e causa dano
        ci.cancel();

        if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld serverWorld) {
            // Toca som e partículas de explosão
            this.playSound(SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 1.0F, 1.0F);
            serverWorld.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, this.getX(), this.getY() + 0.5, this.getZ(), 1, 0, 0, 0, 0);

            // Gera 8 fragmentos de slime espalhados
            for (int i = 0; i < 8; i++) {
                SlimeEntity fragmento = EntityType.SLIME.create(serverWorld, SpawnReason.MOB_SUMMONED);
                if (fragmento != null) {
                    fragmento.setSize(1, true); // Tamanho mínimo de slime
                    fragmento.addCommandTag("fragmento_creeper"); // Marca como fragmento
                    fragmento.refreshPositionAndAngles(this.getX(), this.getY() + 0.5, this.getZ(), this.random.nextFloat() * 360.0F, 0.0F);

                    // Velocidade aleatória para espalhar os fragmentos no ar
                    double vx = (this.random.nextDouble() - 0.5) * 0.9;
                    double vy = 0.35 + this.random.nextDouble() * 0.35;
                    double vz = (this.random.nextDouble() - 0.5) * 0.9;
                    fragmento.setVelocity(vx, vy, vz);

                    serverWorld.spawnEntity(fragmento);
                }
            }
        }

        // Remove o Creeper após explodir
        this.discard();
    }
}

