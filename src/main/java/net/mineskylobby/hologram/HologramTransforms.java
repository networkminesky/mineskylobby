package net.mineskylobby.hologram;

import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class HologramTransforms {

    private HologramTransforms() {
    }

    static Quaternionf baseRotation(float yawDegrees, float pitchDegrees) {
        return new Quaternionf()
                .rotateY((float) Math.toRadians(yawDegrees))
                .rotateX((float) Math.toRadians(-pitchDegrees));
    }

    /**
     * Ponto central do modelo em espaco local do display (cubo 0-1 para blocos).
     * Rotacoes nativas do display ocorrem em torno de (0,0,0) — o canto — por isso
     * compensamos com T = pivot - L*S*R*pivot para girar em torno do centro.
     */
    static Vector3f modelPivot(HologramDefinition.DisplayType type) {
        return switch (type) {
            case BLOCK -> new Vector3f(0.5f, 0.5f, 0.5f);
            case ITEM -> new Vector3f(0.5f, 0.5f, 0.5f);
        };
    }

    static Transformation compose(HologramDefinition definition, float seconds) {
        Transformation animation = definition.animation().compute(
                definition.displayScale(),
                seconds,
                definition.animationSpeed()
        );

        Quaternionf leftRot = baseRotation(definition.displayYaw(), definition.displayPitch())
                .mul(animation.getLeftRotation());
        Quaternionf rightRot = new Quaternionf(animation.getRightRotation());
        Vector3f scale = new Vector3f(animation.getScale());
        Vector3f bob = new Vector3f(animation.getTranslation());

        Vector3f pivot = modelPivot(definition.type());
        Vector3f rotatedPivot = transformPivot(pivot, leftRot, scale, rightRot);

        Vector3f translation = new Vector3f(pivot)
                .sub(rotatedPivot)
                .add(definition.displayOffset())
                .add(bob);

        return new Transformation(translation, leftRot, scale, rightRot);
    }

    private static Vector3f transformPivot(Vector3f pivot, Quaternionf left, Vector3f scale, Quaternionf right) {
        Vector3f result = new Vector3f(pivot);
        right.transform(result);
        result.mul(scale);
        left.transform(result);
        return result;
    }
}