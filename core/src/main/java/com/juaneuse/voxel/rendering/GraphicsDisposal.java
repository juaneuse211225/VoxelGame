package com.juaneuse.voxel.rendering;

import com.badlogic.gdx.utils.Disposable;

/** Release all owned resources and retain the first failure for reporting. */
public final class GraphicsDisposal {
    private GraphicsDisposal() {
    }

    public static Throwable release(Throwable first, Disposable resource) {
        if (resource == null) {
            return first;
        }
        try {
            resource.dispose();
        } catch (RuntimeException | Error failure) {
            if (first == null) {
                return failure;
            }
            if (first != failure) {
                first.addSuppressed(failure);
            }
        }
        return first;
    }

    public static void rethrow(Throwable failure) {
        if (failure instanceof RuntimeException exception) {
            throw exception;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
