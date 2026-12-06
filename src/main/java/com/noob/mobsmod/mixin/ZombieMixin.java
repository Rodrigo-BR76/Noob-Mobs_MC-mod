package com.noob.mobsmod.mixin;

import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.HuskEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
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

@Mixin(ZombieEntity.class)
public abstract class ZombieMixin extends HostileEntity {

    // Variáveis do Zumbi (Círculos)
    @Unique private boolean circuloConfigurado = false;
    @Unique private double centroX;
    @Unique private double centroZ;
    @Unique private double raio;
    @Unique private double velocidadeAngular;
    @Unique private double anguloAtual;

    // Variável do Afogado (Boiar e afundar)
    @Unique private boolean afogadoSubindo = true;

    // Variáveis da Múmia / Husk (Linha reta e sumir se errar)
    @Unique private boolean mumiaConfigurada = false;
    @Unique private float mumiaAnguloFixo;
    @Unique private double mumiaDirX;
    @Unique private double mumiaDirZ;
    @Unique private int mumiaTempoVida = 0;
    @Unique private boolean mumiaAcertouAlvo = false;

    protected ZombieMixin(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    // 1. Remove toda a IA padrão (vale para Zumbi, Afogado e Múmia)
    @Inject(method = "initGoals", at = @At("HEAD"), cancellable = true)
    private void removerIAPadrao(CallbackInfo ci) {
        ci.cancel();
    }

    // 2. Executa o comportamento específico de cada variante
    @Inject(method = "tick", at = @At("TAIL"))
    private void gerenciarComportamento(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        // ==========================================
        // COMPORTAMENTO 1: AFOGADO (Bóia e afunda)
        // ==========================================
        if ((Object) this instanceof DrownedEntity) {
            this.getNavigation().stop();

            if (this.isTouchingWater()) {
                if (this.isOnGround()) {
                    this.afogadoSubindo = true;
                }
                if (!this.isSubmergedInWater()) {
                    this.afogadoSubindo = false;
                }

                double velY = this.afogadoSubindo ? 0.045 : -0.035;
                this.setVelocity(0.0, velY, 0.0);
                this.velocityModified = true;
            } else {
                this.setVelocity(0.0, this.getVelocity().y, 0.0);
            }
            return;
        }

        // ==========================================
        // COMPORTAMENTO 2: MÚMIA / HUSK (Linha reta)
        // ==========================================
        if ((Object) this instanceof HuskEntity) {
            this.getNavigation().stop();

            // Trava a direção inicial ao surgir
            if (!this.mumiaConfigurada) {
                this.mumiaAnguloFixo = this.getYaw();
                double radianos = Math.toRadians(this.mumiaAnguloFixo);
                this.mumiaDirX = -Math.sin(radianos);
                this.mumiaDirZ = Math.cos(radianos);
                this.mumiaConfigurada = true;
            }

            // Mantém o corpo e a cabeça travados na mesma direção
            this.setYaw(this.mumiaAnguloFixo);
            this.setBodyYaw(this.mumiaAnguloFixo);
            this.setHeadYaw(this.mumiaAnguloFixo);

            // Aplica movimento constante em linha reta (mantendo a gravidade no eixo Y)
            Vec3d velAtual = this.getVelocity();
            this.setVelocity(this.mumiaDirX * 0.22, velAtual.y, this.mumiaDirZ * 0.22);
            this.velocityModified = true;

            // Verifica se encostou em algum jogador na sua linha reta para atacar
            if (this.getWorld() instanceof ServerWorld serverWorld) {
                List<PlayerEntity> jogadoresProximos = serverWorld.getEntitiesByClass(
                        PlayerEntity.class,
                        this.getBoundingBox().expand(0.35),
                        player -> player.isAlive() && !player.isCreative() && !player.isSpectator()
                );

                if (!jogadoresProximos.isEmpty()) {
                    PlayerEntity alvo = jogadoresProximos.get(0);
                    if (this.tryAttack(serverWorld, alvo)) {
                        this.mumiaAcertouAlvo = true;
                    }
                }
            }

            this.mumiaTempoVida++;

            // Se passou de 5 segundos (100 ticks) ou bateu em uma parede sem ter acertado ninguém, some!
            if (this.mumiaTempoVida >= 100 || this.horizontalCollision) {
                if (!this.mumiaAcertouAlvo) {
                    if (this.getWorld() instanceof ServerWorld serverWorld) {
                        serverWorld.spawnParticles(
                                new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.SAND.getDefaultState()),
                                this.getX(), this.getY() + 1.0, this.getZ(),
                                25, 0.3, 0.7, 0.3, 0.05
                        );
                    }
                    this.playSound(SoundEvents.BLOCK_SAND_BREAK, 1.0F, 0.8F);
                    this.discard();
                } else if (this.mumiaTempoVida >= 100) {
                    // Mesmo se acertou, após completar sua corrida reta também desaparece
                    this.discard();
                }
            }
            return;
        }

        // ==========================================
        // COMPORTAMENTO 3: ZUMBI COMUM (Círculos)
        // ==========================================
        if (!this.circuloConfigurado) {
            this.raio = 2.0 + this.random.nextDouble() * 4.0;
            this.anguloAtual = this.random.nextDouble() * Math.PI * 2;

            this.centroX = this.getX() - Math.cos(this.anguloAtual) * this.raio;
            this.centroZ = this.getZ() - Math.sin(this.anguloAtual) * this.raio;

            double direcao = this.random.nextBoolean() ? 1.0 : -1.0;
            this.velocidadeAngular = (0.02 + this.random.nextDouble() * 0.02) * direcao;

            if (this.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED) != null) {
                this.getAttributeInstance(EntityAttributes.MOVEMENT_SPEED).setBaseValue(0.13);
            }

            this.circuloConfigurado = true;
        }

        this.anguloAtual += this.velocidadeAngular;
        double destinoX = this.centroX + Math.cos(this.anguloAtual) * this.raio;
        double destinoZ = this.centroZ + Math.sin(this.anguloAtual) * this.raio;

        this.getNavigation().startMovingTo(destinoX, this.getY(), destinoZ, 1.0);
    }
}
