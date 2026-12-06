package com.noob.mobsmod.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.BowAttackGoal;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSkeletonEntity.class)
public abstract class SkeletonMixin extends HostileEntity {

    @Unique private boolean configurado = false;
    @Unique private boolean emergindo = true;
    @Unique private double alturaAlvoY;

    protected SkeletonMixin(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    // 1. Mantém apenas a IA de mirar e atirar flechas (remove caminhada e fuga do sol)
    @Inject(method = "initGoals", at = @At("HEAD"), cancellable = true)
    private void configurarIATorreta(CallbackInfo ci) {
        ci.cancel();

        AbstractSkeletonEntity self = (AbstractSkeletonEntity) (Object) this;
        // Atira flechas à distância sem precisar andar
        this.goalSelector.add(1, new BowAttackGoal<>(self, 0.0D, 20, 20.0F));
        // Mira apenas em jogadores
        this.targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    // 2. Faz o esqueleto sair do chão e depois ficar travado no lugar
    @Inject(method = "tickMovement", at = @At("TAIL"))
    private void emergirEParar(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        // No primeiro tick após nascer, afunda ele 2 blocos abaixo do chão
        if (!this.configurado) {
            this.alturaAlvoY = this.getY();
            this.setPosition(this.getX(), this.alturaAlvoY - 2.0, this.getZ());
            this.noClip = true; // Permite atravessar a terra/pedra ao subir
            this.setNoGravity(true);

            // Zera a velocidade de caminhada
            if (this.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED) != null) {
                this.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED).setBaseValue(0.0D);
            }

            this.configurado = true;
        }

        // Fase 1: Subindo verticalmente de dentro do chão
        if (this.emergindo) {
            this.setVelocity(0.0, 0.06, 0.0);
            this.velocityModified = true;

            // Gera partículas de terra/bloco enquanto sai do chão
            if (this.getWorld() instanceof ServerWorld serverWorld) {
                BlockPos posChao = BlockPos.ofFloored(this.getX(), this.alturaAlvoY - 0.5, this.getZ());
                if (!serverWorld.isAir(posChao)) {
                    serverWorld.spawnParticles(
                            new BlockStateParticleEffect(ParticleTypes.BLOCK, serverWorld.getBlockState(posChao)),
                            this.getX(), this.alturaAlvoY + 0.1, this.getZ(),
                            4, 0.3, 0.1, 0.3, 0.05
                    );
                }
            }

            // Quando atingir a superfície, devolve a física normal e trava no chão
            if (this.getY() >= this.alturaAlvoY) {
                this.setPosition(this.getX(), this.alturaAlvoY, this.getZ());
                this.noClip = false;
                this.setNoGravity(false);
                this.emergindo = false;
                this.playSound(SoundEvents.BLOCK_GRAVEL_BREAK, 1.0F, 0.8F);
            }
        } else {
            // Fase 2: Já na superfície, impede qualquer movimento horizontal (fica estático atirando)
            Vec3d vel = this.getVelocity();
            this.setVelocity(0.0, vel.y, 0.0);
            this.getNavigation().stop();
        }
    }
}
