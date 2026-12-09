package com.wf.combinedassault.render;

import com.wf.combinedassault.CombinedAssault;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.message.Message;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Veil (via Sable) logs ERROR "Unsupported Uniform Type: bool" per bool uniform of every program it inspects, shaderpack
 * (Iris) programs included: its ShaderInstanceMixin has no GL_BOOL case. Harmless: Iris sets its own uniforms. One
 * WARN instead. TODO: drop once Veil maps bool uniforms.
 */
final class VeilBoolUniforms extends AbstractFilter {
    private static final Pattern NOISE = Pattern.compile("Unsupported Uniform Type: (bool|bvec[234])");

    private final AtomicInteger seen = new AtomicInteger();

    private VeilBoolUniforms() {
        super(Result.NEUTRAL, Result.NEUTRAL);
    }

    /** Before the first shaderpack load; no-op without Veil. */
    static void install() {
        if (LogManager.getLogger("Veil") instanceof Logger veil) {
            veil.addFilter(new VeilBoolUniforms());
        }
    }

    private Result filter(String text) {
        if (!NOISE.matcher(text).matches()) {
            return Result.NEUTRAL;
        }
        if (seen.getAndIncrement() == 0) {
            CombinedAssault.LOGGER.warn("Veil skips bool uniforms of shader programs (shaderpack); harmless, further "
                    + "'Unsupported Uniform Type' errors suppressed");
        }
        return Result.DENY;
    }

    @Override
    public Result filter(LogEvent event) {
        return filter(event.getMessage().getFormattedMessage());
    }

    @Override
    public Result filter(Logger logger, Level level, Marker marker, Message msg, Throwable t) {
        return msg == null ? Result.NEUTRAL : filter(msg.getFormattedMessage());
    }

    @Override
    public Result filter(Logger logger, Level level, Marker marker, String msg, Object... params) {
        return msg == null ? Result.NEUTRAL : filter(params.length == 0 ? msg
                : org.apache.logging.log4j.message.ParameterizedMessage.format(msg, params));
    }
}
