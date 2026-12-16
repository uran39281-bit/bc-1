package com.blackice.bc1.editor;

import android.content.Context;
import android.os.StatFs;
import com.blackice.bc1.core.*;
import com.blackice.bc1.engine.bc.DecoderBudget;
import com.blackice.bc1.engine.bc.EncoderCaps;
import com.blackice.bc1.engine.bc.HdrCheck;
import java.io.IOException;
import java.util.Locale;

/** One check for the export sheet and service. Run media probing on a worker. */
public final class ExportPreflight {
    public final ExportPlanner.Plan plan;
    public final ExportSpan span;
    public final boolean ice;
    public final String note;
    public final long size, required;

    private ExportPreflight(ExportPlanner.Plan plan, ExportSpan span, boolean ice, String note, int passes) {
        this.plan = plan;
        this.span = span;
        this.ice = ice;
        this.note = note;
        size = plan.estimatedBytes(span.durationMs());
        required = ExportPlanner.stagingBytes(plan, span.durationMs(), passes);
    }

    public static ExportPreflight inspect(Context context, EditProject project, ExportPlanner.Plan plan,
                                          ExportEngine preferred, ExportSpan span) throws IOException {
        if (!EncoderCaps.supportsBitrate(plan)) throw new IOException("The encoder cannot use these settings. Try a lower bitrate.");
        RenderPlan render = new RenderPlan(project, false);
        int[] demand = render.decoderDemand();
        int decoders = 0;
        for (int d : demand) decoders += d;
        boolean hdr = HdrCheck.anyHdr(context, project);
        ExportEngine.Route route = ExportEngine.route(preferred, decoders, hdr,
                RenderPlan.usesBlend(project), RenderPlan.usesOverlayEffects(project));
        boolean audio = RenderPlan.usesIceAudio(project);
        boolean ice = audio || span.selected || route.engine == ExportEngine.BC_CORE
                || (PreviewProxy.withoutVisualClips(project) && !project.overlays.isEmpty());
        String note = span.selected ? "Selected range uses ICE Lite." :
                audio && route.engine != ExportEngine.BC_CORE ? "ICE Lite preserves the timeline audio settings." : route.reason;
        if (hdr && ice) note = "HDR without tone mapping in ICE Lite. Colors may look different.";
        if (hdr && !ice) note = "Media3 converts HDR to SDR.";
        int passes = 1;
        if (ice && decoders > DecoderBudget.MIN) {
            int budget = DecoderBudget.estimate(context, project, OutputSpec.of(project, plan.shortEdge)).budget;
            passes = Staging.split(demand, budget).size();
        }
        return new ExportPreflight(plan, span, ice, note, passes);
    }

    public static long free(Context context) {
        return new StatFs(context.getCacheDir().getPath()).getAvailableBytes();
    }

    public void checkSpace(Context context) throws IOException {
        long free = free(context);
        if (free < required) throw new IOException(String.format(Locale.US,
                "Free up %.1f MB to export (%.1f MB required, %.1f MB available).",
                (required - free) / 1e6, required / 1e6, free / 1e6));
    }
}
