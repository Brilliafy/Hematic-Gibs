package dev.litewer.hematic;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

/** Common side proxy (no-op network receivers). */
public class CommonProxy {
    public void preInit() {
    }

    public void init() {
    }

    public void onFilms(BloodNetwork.FilmsMessage message) {
    }

    public void onDrops(BloodNetwork.DropsMessage message) {
    }

    public void onCoat(BloodNetwork.CoatMessage message) {
    }

    public void onDissolves(BloodNetwork.DissolvesMessage message) {
    }

    public void onGore(BloodNetwork.GoreMessage message) {
    }

    public void onSplatter(BloodNetwork.SplatterMessage message) {
    }

    public void onGibsCreated(EntityLivingBase entity, int gibCount, boolean explosion, float particleScale) {
    }

    public void onGibLanded(Entity gib) {
    }
}
