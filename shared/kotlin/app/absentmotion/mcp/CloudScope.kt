package app.absentmotion.mcp

class CloudScope(edit: Boolean, preview: Boolean, private val fullControl: Boolean = false) {
    @Volatile private var stopped = false

    fun active(): Boolean = !stopped

    fun stop() {
        stopped = true
    }

    private var project: String? = null
    private val allowed = if (fullControl) McpTools.all.map { it.name }.toSet() else buildSet {
        addAll(listOf("project_info", "layers_list", "layer_info", "shapes_list", "effects_list", "animations_list", "transitions_list", "motion_presets", "motion_plan"))
        if (preview) add("frame_preview")
        if (edit) addAll(listOf(
            "text_add", "text_update", "shape_add", "layer_update", "layer_fit", "layer_duplicate",
            "layer_reorder", "layer_trim", "layer_blend", "layer_mask", "layer_color", "layer_parent",
            "keyframes_batch", "keyframes_set", "effect_add", "effect_update", "animation_add",
            "camera_add", "camera_move", "playhead_set", "project_save",
        ))
    }

    fun allows(name: String): Boolean = active() && name in allowed

    fun requireAccess(name: String, current: String?) {
        if (!allows(name)) throw JsonRpcError(-32601, "Cloud permission denied")
        if (fullControl) return
        if (current.isNullOrBlank()) throw JsonRpcError(-32602, "Open the intended project on the phone")
        if (project == null && name == "project_info") project = current
        if (project == null) throw JsonRpcError(-32602, "Call project_info first")
        if (project != current) throw JsonRpcError(-32602, "Cloud session belongs to another project")
    }
}
