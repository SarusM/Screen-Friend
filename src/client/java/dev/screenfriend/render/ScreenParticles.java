package dev.screenfriend.render;

import dev.screenfriend.config.ConfigIO;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Tiny screen-space particle system for the friend's footfalls and hops —
 * little colored specks that scatter and fade, in the spirit of the particles
 * mobs leave in the world. Ticked at 20 TPS, rendered with interpolation.
 */
public final class ScreenParticles {

	private static final class Particle {
		float x, y, prevX, prevY;
		float velX, velY;
		int life, maxLife;
		int color;
		int size;
		boolean gravity;
	}

	private static final List<Particle> PARTICLES = new ArrayList<>();
	private static final Random RANDOM = new Random();
	private static final int MAX_PARTICLES = 160;

	private ScreenParticles() {
	}

	/** Scattering burst (hop landings/launches). */
	public static void burst(float x, float y, int color, int count, float spread) {
		if (!ConfigIO.get().showParticles) {
			return;
		}
		for (int i = 0; i < count && PARTICLES.size() < MAX_PARTICLES; i++) {
			Particle particle = new Particle();
			particle.x = particle.prevX = x + (RANDOM.nextFloat() - 0.5f) * 6;
			particle.y = particle.prevY = y - RANDOM.nextFloat() * 2;
			particle.velX = (RANDOM.nextFloat() - 0.5f) * 2 * spread;
			particle.velY = -RANDOM.nextFloat() * 1.4f - 0.2f;
			particle.maxLife = particle.life = 10 + RANDOM.nextInt(10);
			particle.color = color;
			particle.size = 1 + RANDOM.nextInt(2);
			particle.gravity = true;
			PARTICLES.add(particle);
		}
	}

	/** Single slow-fading speck (walking trails, e.g. snow golem snow). */
	public static void trail(float x, float y, int color) {
		if (!ConfigIO.get().showParticles || PARTICLES.size() >= MAX_PARTICLES) {
			return;
		}
		Particle particle = new Particle();
		particle.x = particle.prevX = x + (RANDOM.nextFloat() - 0.5f) * 8;
		particle.y = particle.prevY = y - RANDOM.nextFloat() * 2;
		particle.velX = 0;
		particle.velY = 0.05f;
		particle.maxLife = particle.life = 25 + RANDOM.nextInt(15);
		particle.color = color;
		particle.size = 1;
		particle.gravity = false;
		PARTICLES.add(particle);
	}

	public static void tick() {
		Iterator<Particle> iterator = PARTICLES.iterator();
		while (iterator.hasNext()) {
			Particle particle = iterator.next();
			particle.prevX = particle.x;
			particle.prevY = particle.y;
			if (particle.gravity) {
				particle.velY += 0.18f;
				particle.velX *= 0.92f;
			}
			particle.x += particle.velX;
			particle.y += particle.velY;
			if (--particle.life <= 0) {
				iterator.remove();
			}
		}
	}

	public static void render(GuiGraphics graphics, float partialTick) {
		for (Particle particle : PARTICLES) {
			float x = particle.prevX + (particle.x - particle.prevX) * partialTick;
			float y = particle.prevY + (particle.y - particle.prevY) * partialTick;
			int alpha = (int) (255f * particle.life / particle.maxLife);
			int color = (alpha << 24) | (particle.color & 0xFFFFFF);
			int xi = Math.round(x);
			int yi = Math.round(y);
			graphics.fill(xi, yi, xi + particle.size, yi + particle.size, color);
		}
	}

	public static void reset() {
		PARTICLES.clear();
	}
}
