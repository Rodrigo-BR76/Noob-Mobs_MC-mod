package com.noob.mobsmod.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(PhantomEntity.class)
public abstract class PhantomMixin extends FlyingEntity {

    @Unique private boolean trajetoriaDefinida = false;
    @Unique private Vec3d vetorQueda = new Vec3d(0.0, -0.75, 0.0);
    @Unique private float pitchQueda = 85.0F;
    @Unique private float yawQueda = 0.0F;
    @Unique private int ticksNoAr = 0;

    protected PhantomMixin(EntityType<? extends FlyingEntity> entityType, World world) {
        super(entityType, world);
    }

    // 1. Remove toda a IA original de planar e circular no céu
    @Inject(method = "initGoals", at = @At("HEAD"), cancellable = true)
    private void removerIAFantasma(CallbackInfo ci) {
        ci.cancel();
    }

    // 2. Mira na direção do jogador ao surgir, despenca em linha reta e se desmancha no chão
    @Inject(method = "tick", at = @At("TAIL"))
    private void despencarEmDirecaoAoJogador(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        // Calcula a direção do jogador uma única vez ao surgir no ar
        if (!this.trajetoriaDefinida) {
            PlayerEntity jogadorMaisProximo = this.getWorld().getClosestPlayer(this, 40.0);

            if (jogadorMaisProximo != null && !jogadorMaisProximo.isSpectator()) {
                Vec3d origem = this.getPos();
                Vec3d destino = jogadorMaisProximo.getPos().add(0.0, 0.5, 0.0);
                Vec3d diferenca = destino.subtract(origem);

                // Se o jogador estiver abaixo ou na mesma altura, aponta direto para ele
                if (diferenca.lengthSquared() > 0.01) {
                    Vec3d direcaoNormalizada = diferenca.normalize();
                    // Garante que ele sempre caia para baixo (velocidade Y no mínimo -0.45)
                    double velY = Math.min(direcaoNormalizada.y * 0.85, -0.45);
                    this.vetorQueda = new Vec3d(direcaoNormalizada.x * 0.85, velY, direcaoNormalizada.z * 0.85);

                    // Calcula os ângulos visuais para o modelo 3D apontar para o jogador
                    double distHorizontal = Math.sqrt(diferenca.x * diferenca.x + diferenca.z * diferenca.z);
                    this.yawQueda = (float) (Math.atan2(diferenca.z, diferenca.x) * (180.0 / Math.PI)) - 90.0F;
                    this.pitchQueda = (float) (-(Math.atan2(diferenca.y, distHorizontal) * (180.0 / Math.PI)));
                }
            } else {
                // Se não houver jogador por perto, cai verticalmente
                this.yawQueda = this.getYaw();
                this.pitchQueda = 85.0F;
            }

            this.trajetoriaDefinida = true;
        }

        this.ticksNoAr++;

        // Mantém o corpo apontado na direção da queda
        this.setYaw(this.yawQueda);
        this.setBodyYaw(this.yawQueda);
        this.setHeadYaw(this.yawQueda);
        this.setPitch(this.pitchQueda);

        // Aplica a velocidade constante em linha reta até o impacto
        this.setVelocity(this.vetorQueda);
        this.velocityModified = true;

        // Verifica se atingiu algum jogador no caminho para causar dano de impacto
        if (this.getWorld() instanceof ServerWorld serverWorld) {
            List<PlayerEntity> atingidos = serverWorld.getEntitiesByClass(
                    PlayerEntity.class,
                    this.getBoundingBox().expand(0.4),
                    player -> player.isAlive() && !player.isCreative() && !player.isSpectator()
            );

            if (!atingidos.isEmpty()) {
                this.tryAttack(serverWorld, atingidos.get(0));
                desmancharFantasma(serverWorld);
                return;
            }
        }

        // Ao encostar no chão, parede ou água, se desmancha imediatamente
        if (this.ticksNoAr > 3 && (this.isOnGround() || this.verticalCollision || this.horizontalCollision || this.isTouchingWater())) {
            if (this.getWorld() instanceof ServerWorld serverWorld) {
                desmancharFantasma(serverWorld);
            }
        }
    }

    @Unique
    private void desmancharFantasma(ServerWorld serverWorld) {
        serverWorld.spawnParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.3, this.getZ(), 35, 0.6, 0.2, 0.6, 0.05);
        serverWorld.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, this.getX(), this.getY() + 0.2, this.getZ(), 15, 0.5, 0.1, 0.5, 0.03);
        this.playSound(SoundEvents.ENTITY_PHANTOM_DEATH, 1.0F, 0.7F);
        this.discard();
    }
}
