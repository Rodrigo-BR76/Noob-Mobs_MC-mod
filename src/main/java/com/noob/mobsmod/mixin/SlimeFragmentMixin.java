package com.noob.mobsmod.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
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

@Mixin(SlimeEntity.class)
public abstract class SlimeFragmentMixin extends MobEntity {

    @Unique private int tempoDeVida = 0;

    protected SlimeFragmentMixin(EntityType<? extends MobEntity> entityType, World world) {
        super(entityType, world);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void juntarFragmentos(CallbackInfo ci) {
        if (this.getWorld().isClient) return;

        // Só executa se este Slime for um fragmento gerado pelo Creeper
        if (!this.getCommandTags().contains("fragmento_creeper")) return;

        this.tempoDeVida++;

        // Nos primeiros 3 segundos (60 ticks), apenas quica espalhado sem atacar
        this.setTarget(null);
        if (this.tempoDeVida < 60) return;

        // Procura outros fragmentos num raio de 10 blocos
        List<SlimeEntity> irmaos = this.getWorld().getEntitiesByClass(
                SlimeEntity.class,
                this.getBoundingBox().expand(10.0),
                slime -> slime.isAlive() && slime.getCommandTags().contains("fragmento_creeper")
        );

        // Se sobrou apenas 1 isolado por muito tempo, transforma ele mesmo assim
        if (irmaos.size() <= 1 && this.tempoDeVida > 100) {
            formarSlimeGigante(List.of((SlimeEntity) (Object) this));
            return;
        }

        if (irmaos.size() > 1) {
            // Calcula o ponto central entre todos os fragmentos próximos
            double somaX = 0, somaY = 0, somaZ = 0;
            for (SlimeEntity s : irmaos) {
                somaX += s.getX();
                somaY += s.getY();
                somaZ += s.getZ();
            }
            Vec3d centro = new Vec3d(somaX / irmaos.size(), somaY / irmaos.size(), somaZ / irmaos.size());

            // Puxa o fragmento em direção ao centro
            Vec3d direcao = centro.subtract(this.getPos());
            if (direcao.lengthSquared() > 0.01) {
                Vec3d impulso = direcao.normalize().multiply(0.22);
                this.setVelocity(impulso.x, Math.max(this.getVelocity().y, 0.12), impulso.z);
            }

            // Verifica quantos fragmentos já chegaram bem perto do centro (menos de 1.5 blocos)
            long prontos = irmaos.stream()
                    .filter(s -> s.squaredDistanceTo(centro) < 2.25)
                    .count();

            // Quando a maioria se encostar (ou se passar de 6 segundos), funde no Slime Gigante!
            if (prontos >= Math.min(2, irmaos.size()) || this.tempoDeVida > 120) {
                formarSlimeGigante(irmaos);
            }
        }
    }

    @Unique
    private void formarSlimeGigante(List<SlimeEntity> fragmentos) {
        if (!(this.getWorld() instanceof ServerWorld serverWorld)) return;

        // Evita duplicar a fusão no mesmo tick
        if (!this.isAlive()) return;

        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();

        // Remove todos os fragmentos que se juntaram
        for (SlimeEntity frag : fragmentos) {
            frag.discard();
        }

        // Cria o Slime Gigante no local da junção
        SlimeEntity slimeGigante = EntityType.SLIME.create(serverWorld, SpawnReason.MOB_SUMMONED);
        if (slimeGigante != null) {
            slimeGigante.setSize(4, true); // Tamanho 4 = Slime Gigante padrão (pode aumentar se quiser)
            slimeGigante.refreshPositionAndAngles(x, y, z, this.getYaw(), 0.0F);
            slimeGigante.playSound(SoundEvents.ENTITY_SLIME_SQUISH, 1.5F, 0.6F);
            serverWorld.spawnParticles(ParticleTypes.ITEM_SLIME, x, y + 1.0, z, 30, 0.8, 0.8, 0.8, 0.1);
            serverWorld.spawnEntity(slimeGigante);
        }
    }
}

