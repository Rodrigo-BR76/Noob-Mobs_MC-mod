package com.noob.mobsmod.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.ProjectileAttackGoal;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.raid.RaiderEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WitchEntity.class)
public abstract class WitchMixin extends RaiderEntity {

    @Unique private boolean origemDefinida = false;
    @Unique private double origemX;
    @Unique private double origemZ;

    @Unique private int temporizadorDirecao = 0;
    @Unique private int temporizadorTeleporte = 0;
    @Unique private double dirX = 0.0;
    @Unique private double dirZ = 0.0;
    @Unique private float anguloOlhar = 0.0F;

    protected WitchMixin(EntityType<? extends RaiderEntity> entityType, World world) {
        super(entityType, world);
    }

    @Inject(method = "initGoals", at = @At("RETURN"))
    private void configurarIABruxa(CallbackInfo ci) {
        // Limpa toda a IA original após a inicialização segura
        this.goalSelector.clear(goal -> true);
        this.targetSelector.clear(goal -> true);

        WitchEntity self = (WitchEntity) (Object) this;

        // Mantém o lançamento de poções, mas restringe o alvo apenas ao modo Difícil
        this.goalSelector.add(1, new ProjectileAttackGoal(self, 0.0D, 60, 10.0F));
        this.targetSelector.add(1, new ActiveTargetGoal<>(
                this,
                PlayerEntity.class,
                10,
                true,
                false,
                (target, world) -> world.getDifficulty() == Difficulty.HARD
        ));
    }

    @Inject(method = "tickMovement", at = @At("TAIL"))
    private void moverETeleportarDiagonal(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        // Salva o ponto inicial de surgimento
        if (!this.origemDefinida) {
            this.origemX = this.getX();
            this.origemZ = this.getZ();
            this.origemDefinida = true;
        }

        // Garante que não tenha alvo fora do modo Difícil
        if (this.getWorld().getDifficulty() != Difficulty.HARD && this.getTarget() != null) {
            this.setTarget(null);
        }

        // 1. Contagem de 7 segundos (140 ticks) para sumir e reaparecer na diagonal
        this.temporizadorTeleporte++;
        if (this.temporizadorTeleporte >= 140) {
            this.temporizadorTeleporte = 0;
            teleportarNaDiagonal();
            return;
        }

        // 2. Movimento nas 4 direções cardeais ao redor do ponto de origem (raio máximo de 4 blocos)
        boolean longeDaOrigem = Math.abs(this.getX() - this.origemX) > 4.0 || Math.abs(this.getZ() - this.origemZ) > 4.0;

        if (this.temporizadorDirecao <= 0 || this.horizontalCollision || longeDaOrigem) {
            this.temporizadorDirecao = 20 + this.random.nextInt(20);

            // Se afastou demais da origem, volta em direção ao centro usando um eixo cardeal
            if (longeDaOrigem) {
                double diffX = this.origemX - this.getX();
                double diffZ = this.origemZ - this.getZ();
                if (Math.abs(diffX) > Math.abs(diffZ)) {
                    this.dirX = Math.signum(diffX);
                    this.dirZ = 0.0;
                    this.anguloOlhar = this.dirX > 0 ? -90.0F : 90.0F;
                } else {
                    this.dirX = 0.0;
                    this.dirZ = Math.signum(diffZ);
                    this.anguloOlhar = this.dirZ > 0 ? 0.0F : 180.0F;
                }
            } else {
                int direcao = this.random.nextInt(4);
                switch (direcao) {
                    case 0 -> { this.dirX = 0.0; this.dirZ = 1.0; this.anguloOlhar = 0.0F; }
                    case 1 -> { this.dirX = 0.0; this.dirZ = -1.0; this.anguloOlhar = 180.0F; }
                    case 2 -> { this.dirX = 1.0; this.dirZ = 0.0; this.anguloOlhar = -90.0F; }
                    case 3 -> { this.dirX = -1.0; this.dirZ = 0.0; this.anguloOlhar = 90.0F; }
                }
            }
        }

        this.temporizadorDirecao--;

        double destinoX = this.getX() + (this.dirX * 1.5);
        double destinoZ = this.getZ() + (this.dirZ * 1.5);
        this.getNavigation().startMovingTo(destinoX, this.getY(), destinoZ, 1.0D);

        // Se não estiver mirando em ninguém no Difícil, olha para onde anda
        if (this.getTarget() == null) {
            this.setYaw(this.anguloOlhar);
            this.setBodyYaw(this.anguloOlhar);
            this.setHeadYaw(this.anguloOlhar);
        }
    }

    @Unique
    private void teleportarNaDiagonal() {
        if (!(this.getWorld() instanceof ServerWorld serverWorld)) return;

        // Partículas e som ao sumir
        serverWorld.spawnParticles(ParticleTypes.WITCH, this.getX(), this.getY() + 1.0, this.getZ(), 25, 0.4, 0.8, 0.4, 0.05);
        this.playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0F, 1.2F);

        // Sorteia distância entre 5 e 9 blocos e uma das 4 diagonais
        double distancia = 5.0 + this.random.nextDouble() * 4.0;
        double sinalX = this.random.nextBoolean() ? 1.0 : -1.0;
        double sinalZ = this.random.nextBoolean() ? 1.0 : -1.0;

        // Multiplica por ~0.7071 (seno/cosseno de 45°) para que a distância real na diagonal seja exata (5 a 9 blocos)
        double novoX = this.getX() + (sinalX * distancia * 0.7071);
        double novoZ = this.getZ() + (sinalZ * distancia * 0.7071);

        // Encontra a altura segura do chão na nova posição para não sufocar em blocos
        int topoY = serverWorld.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(novoX), (int) Math.floor(novoZ));
        double novoY = Math.abs(topoY - this.getY()) <= 5 ? topoY : this.getY();

        this.refreshPositionAndAngles(novoX, novoY, novoZ, this.getYaw(), this.getPitch());
        this.getNavigation().stop();

        // Atualiza o novo ponto de surgimento para ela patrulhar em cruz ao redor do novo local
        this.origemX = novoX;
        this.origemZ = novoZ;
        this.temporizadorDirecao = 0;

        // Partículas ao reaparecer
        serverWorld.spawnParticles(ParticleTypes.WITCH, novoX, novoY + 1.0, novoZ, 25, 0.4, 0.8, 0.4, 0.05);
    }
}
