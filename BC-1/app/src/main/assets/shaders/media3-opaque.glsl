// A single video input goes directly to an opaque surface. Finish the same
// straight-alpha layer render with the black blend the compositor would do.
void main() {
    bcRenderLayer();
    fragColor = vec4(fragColor.rgb * fragColor.a, 1.0);
}
