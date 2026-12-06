package com.noob.mobsmod.mixin;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(EndermanEntity.class)
public abstract class EndermanMixin extends HostileEntity {

    @Shadow public abstract void setCarriedBlock(@Nullable BlockState state);
    @Shadow @Nullable public abstract BlockState getCarriedBlock();

    @Unique private boolean configurado = false;
    @Unique private double alturaSuperficieY;
    @Unique private int ticksNaSuperficie = 0;

    // Lista ordenada do mais raro para o menos raro das profundezas
    @Unique
    private static final List<Block> MINERIOS_PROFUNDOS = List.of(
            Blocks.ANCIENT_DEBRIS,
            Blocks.DEEPSLATE_EMERALD_ORE,
            Blocks.EMERALD_ORE,
            Blocks.DEEPSLATE_DIAMOND_ORE,
            Blocks.DIAMOND_ORE,
            Blocks.DEEPSLATE_GOLD_ORE,
            Blocks.GOLD_ORE,
            Blocks.DEEPSLATE_LAPIS_ORE,
            Blocks.DEEPSLATE_REDSTONE_ORE
    );

    protected EndermanMixin(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    // 1. Limpa a IA original
    @Inject(method = "initGoals", at = @At("RETURN"))
    private void removerIAEnderman(CallbackInfo ci) {
        this.goalSelector.clear(goal -> true);
        this.targetSelector.clear(goal -> true);
    }

    // 2. Impede que ele teleporte sozinho ou ao levar dano/água
    @Inject(method = "teleportRandomly", at = @At("HEAD"), cancellable = true)
    private void bloquearTeleporte(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }

    // 3. Busca minério das profundezas, emerge e larga o bloco na superfície
    @Inject(method = "tickMovement", at = @At("TAIL"))
    private void emergirComMinerioRaro(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        World world = this.getWorld();

        // Ao nascer, busca um minério valioso do subsolo e posiciona o Enderman 3 blocos abaixo do chão
        if (!this.configurado) {
            this.alturaSuperficieY = this.getY();
            BlockState minerioEncontrado = extrairMinerioDasProfundezas(world);
            this.setCarriedBlock(minerioEncontrado);

            this.setPosition(this.getX(), this.alturaSuperficieY - 3.0, this.getZ());
            this.noClip = true; // Atravessa o chão sem destruir a superfície
            this.setNoGravity(true);
            this.configurado = true;
        }

        // Enquanto estiver subindo até sair do chão
        if (this.getY() < this.alturaSuperficieY) {
            this.setVelocity(0.0, 0.06, 0.0);
            this.velocityModified = true;
        } else {
            // Chegou na superfície: estabiliza e conta 2 segundos (40 ticks) antes de sumir
            this.setVelocity(0.0, 0.0, 0.0);
            this.ticksNaSuperficie++;

            if (this.ticksNaSuperficie >= 40) {
                BlockState blocoCarregado = this.getCarriedBlock();

                if (blocoCarregado != null && world instanceof ServerWorld serverWorld) {
                    ItemStack itemDrop = new ItemStack(blocoCarregado.getBlock().asItem());
                    if (!itemDrop.isEmpty()) {
                        ItemEntity itemEntity = new ItemEntity(serverWorld, this.getX(), this.getY() + 0.5, this.getZ(), itemDrop);
                        serverWorld.spawnEntity(itemEntity);
                    }
                    serverWorld.spawnParticles(ParticleTypes.PORTAL, this.getX(), this.getY() + 1.5, this.getZ(), 30, 0.4, 0.8, 0.4, 0.1);
                }

                this.playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0F, 0.8F);
                this.discard();
            }
        }
    }

    @Unique
    private BlockState extrairMinerioDasProfundezas(World world) {
        int centroX = (int) Math.floor(this.getX());
        int centroZ = (int) Math.floor(this.getZ());
        int fundoY = world.getBottomY() + 1;
        int limiteSuperiorY = (int) Math.floor(this.alturaSuperficieY) - 5;

        BlockPos melhorPos = null;
        int melhorIndiceRaridade = Integer.MAX_VALUE;

        // Procura minérios reais em uma coluna 3x3 desde o fundo do mundo até 5 blocos abaixo da superfície
        for (int y = fundoY; y <= limiteSuperiorY; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos pos = new BlockPos(centroX + dx, y, centroZ + dz);
                    Block bloco = world.getBlockState(pos).getBlock();
                    int indice = MINERIOS_PROFUNDOS.indexOf(bloco);

                    if (indice != -1 && indice < melhorIndiceRaridade) {
                        melhorIndiceRaridade = indice;
                        melhorPos = pos;
                    }
                }
            }
        }

        // Se encontrou um minério real no subsolo, remove ele de lá para o Enderman trazer à superfície
        if (melhorPos != null) {
            BlockState estadoReal = world.getBlockState(melhorPos);
            world.removeBlock(melhorPos, false);
            return estadoReal;
        }

        // Caso não haja minérios abaixo (ex: mundo Superplano), sorteia um minério profundo por raridade
        int sorteio = this.random.nextInt(100);
        if (sorteio < 5) return Blocks.ANCIENT_DEBRIS.getDefaultState();             // 5% Detritos Ancestrais
        if (sorteio < 15) return Blocks.DEEPSLATE_EMERALD_ORE.getDefaultState();    // 10% Esmeralda de Ardósia
        if (sorteio < 35) return Blocks.DEEPSLATE_DIAMOND_ORE.getDefaultState();    // 20% Diamante de Ardósia
        if (sorteio < 60) return Blocks.DEEPSLATE_GOLD_ORE.getDefaultState();       // 25% Ouro de Ardósia
        if (sorteio < 80) return Blocks.DEEPSLATE_LAPIS_ORE.getDefaultState();      // 20% Lápis-Lazúli de Ardósia
        return Blocks.DEEPSLATE_REDSTONE_ORE.getDefaultState();                     // 20% Redstone de Ardósia
    }
}
