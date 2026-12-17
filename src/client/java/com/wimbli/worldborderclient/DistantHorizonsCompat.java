package com.wimbli.worldborderclient;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthDirection;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderPassEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import cpw.mods.fml.common.FMLLog;

/** Optional public-API integration; this class is loaded only when DH is installed. */
public final class DistantHorizonsCompat
{
    private static int passes;
    private static boolean captured, disabled;

    private DistantHorizonsCompat() {}

    public static void register()
    {
        DhApi.events.bind(DhApiBeforeRenderSetupEvent.class, new DhApiBeforeRenderSetupEvent()
        {
            @Override public void beforeSetup(DhApiEventParam<DhApiRenderParam> event)
            {
                passes = 0; captured = false;
                // Preserve the opaque snapshot during a separately deferred transparent pass.
                if (event.value.renderPass != EDhApiRenderPass.TRANSPARENT)
                    DistantTerrainDepth.beginFrame();
            }
        });
        DhApi.events.bind(DhApiBeforeRenderPassEvent.class, new DhApiBeforeRenderPassEvent()
        {
            @Override public void beforeRender(DhApiEventParam<DhApiRenderParam> event)
            {
                // In combined mode both callbacks have OPAQUE_AND_TRANSPARENT as their
                // API pass. The second terrain callback occurs before water is drawn.
                if (++passes == 2 && event.value.renderPass == EDhApiRenderPass.OPAQUE_AND_TRANSPARENT)
                    capture(event.value);
            }
        });
        DhApi.events.bind(DhApiBeforeFogRenderEvent.class, new DhApiBeforeFogRenderEvent()
        {
            @Override public void beforeRender(DhApiCancelableEventParam<EventParam> event)
            {
                DhApiRenderParam param = event.value.getRenderParam();
                // Opaque-only mode has no second terrain callback. This event fires
                // even when fog is disabled, before postprocessing rebinds framebuffers.
                if (!captured && passes == 1 && param.renderPass != EDhApiRenderPass.TRANSPARENT)
                    capture(param);
            }
        });
    }

    private static void capture(DhApiRenderParam param)
    {
        if (disabled || !DistantTerrainDepth.isNeeded()) return;
        try
        {
            DistantTerrainDepth.capture(param.dhMvmProjMatrix.getValuesAsArray(),
                -0.05F * param.dhProjectionMatrix.m22, -0.05F * param.dhProjectionMatrix.m32,
                DhApi.Delayed.renderProxy.getDepthDirection() == EDhApiDepthDirection.REVERSE_Z,
                DhApi.Delayed.renderProxy.getDepthRange() == EDhApiDepthRange.ZERO_TO_POS_ONE);
            captured = true;
        }
        catch (RuntimeException | LinkageError ex)
        {
            disabled = true;
            FMLLog.warning("WorldBorder: DH depth compatibility disabled: %s", ex.toString());
        }
    }
}
