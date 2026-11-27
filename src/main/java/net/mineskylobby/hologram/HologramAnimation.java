package net.mineskylobby.hologram;

import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public enum HologramAnimation {

    NONE,

    /** Flutuação com rotação suave lateral — simula antigravidade. */
    FLOAT,

    /** Flutuação igual ao FLOAT, mas girando sobre o eixo Y. */
    FLOAT2,

    /** Flutuação com giro invertido e leves variações de inclinação. */
    FLOAT3,

    /** Rotação contínua no eixo Y. */
    SPIN,

    /** Pulsação de escala (respiração). */
    PULSE,

    /** Balanço horizontal suave. */
    SWAY,

    /** Quicada vertical com leve compressão na base. */
    BOUNCE,

    /** Movimento circular leve no plano XZ. */
    ORBIT,

    /** Oscilação rápida de rotação (tremor estilizado). */
    WIGGLE;

    public static HologramAnimation fromString(String name) {
        if (name == null || name.isBlank()) {
            return NONE;
        }
        return switch (name.trim().toLowerCase()) {
            case "float2", "float_2" -> FLOAT2;
            case "float3", "float_3" -> FLOAT3;
            default -> {
                try {
                    yield valueOf(name.trim().toUpperCase());
                } catch (IllegalArgumentException ex) {
                    yield NONE;
                }
            }
        };
    }

    public Transformation compute(Vector3f baseScale, float seconds, float speed) {
        float t = seconds * speed;

        return switch (this) {
            case NONE -> new Transformation(
                    new Vector3f(),
                    new Quaternionf(),
                    new Vector3f(baseScale),
                    new Quaternionf()
            );

            case FLOAT -> floatMotion(t, baseScale, new Quaternionf()
                    .rotateY((float) Math.sin(t * 0.7) * 0.08f)
                    .rotateX((float) Math.sin(t * 1.4) * 0.18f)
                    .rotateZ((float) Math.cos(t * 1.1) * 0.12f));

            case FLOAT2 -> floatMotion(t, baseScale, new Quaternionf().rotateY(t * 1.8f));

            case FLOAT3 -> floatMotion(t, baseScale, new Quaternionf()
                    .rotateY(-t * 1.5f)
                    .rotateX((float) Math.sin(t * 2.3) * 0.12f)
                    .rotateZ((float) Math.cos(t * 1.8) * 0.09f));

            case SPIN -> new Transformation(
                    new Vector3f(),
                    new Quaternionf().rotateY(t * 1.8f),
                    new Vector3f(baseScale),
                    new Quaternionf()
            );

            case PULSE -> {
                float factor = 1f + (float) Math.sin(t * 3.0) * 0.08f;
                yield new Transformation(
                        new Vector3f(),
                        new Quaternionf(),
                        new Vector3f(baseScale.x * factor, baseScale.y * factor, baseScale.z * factor),
                        new Quaternionf()
                );
            }

            case SWAY -> new Transformation(
                    new Vector3f((float) Math.sin(t * 2.2) * 0.15f, 0, 0),
                    new Quaternionf().rotateZ((float) Math.sin(t * 2.2) * 0.06f),
                    new Vector3f(baseScale),
                    new Quaternionf()
            );

            case BOUNCE -> {
                float bounce = (float) Math.abs(Math.sin(t * 2.8)) * 0.18f;
                float squash = 1f - bounce * 0.15f;
                float stretch = 1f + bounce * 0.1f;
                yield new Transformation(
                        new Vector3f(0, bounce, 0),
                        new Quaternionf(),
                        new Vector3f(baseScale.x * stretch, baseScale.y * squash, baseScale.z * stretch),
                        new Quaternionf()
                );
            }

            case ORBIT -> new Transformation(
                    new Vector3f(
                            (float) Math.cos(t * 1.6) * 0.12f,
                            (float) Math.sin(t * 2.0) * 0.06f,
                            (float) Math.sin(t * 1.6) * 0.12f
                    ),
                    new Quaternionf().rotateY(t * 0.8f),
                    new Vector3f(baseScale),
                    new Quaternionf()
            );

            case WIGGLE -> new Transformation(
                    new Vector3f(),
                    new Quaternionf()
                            .rotateX((float) Math.sin(t * 6.0) * 0.12f)
                            .rotateZ((float) Math.cos(t * 5.5) * 0.12f)
                            .rotateY((float) Math.sin(t * 4.0) * 0.08f),
                    new Vector3f(baseScale),
                    new Quaternionf()
            );
        };
    }

    private static Transformation floatMotion(float t, Vector3f baseScale, Quaternionf rotation) {
        float bob = (float) Math.sin(t * 2.0) * 0.12f;
        return new Transformation(
                new Vector3f(0, bob, 0),
                rotation,
                new Vector3f(baseScale),
                new Quaternionf()
        );
    }
}