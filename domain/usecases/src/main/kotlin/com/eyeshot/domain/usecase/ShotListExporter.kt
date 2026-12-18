package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.CameraProfile
import com.eyeshot.domain.model.Project
import com.eyeshot.domain.model.ShotList

/** Text exports of a shot list. (PDF is rendered on Android in core:media.) */
object ShotListExporter {
    private fun csvCell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun seconds(ms: Long?): String = ms?.let { "%.1f".format(it / 1000.0) } ?: ""

    fun csv(project: Project, lists: List<ShotList>, camera: CameraProfile?): String = buildString {
        appendLine("project,shot_list,position,title,framing,angle,movement,duration_s,completed,resolution,fps,shutter,iso,white_balance_k,nd,stabilization,notes")
        for (list in lists) for (item in list.items.sortedBy { it.position }) {
            val s = item.savedSettings
            val row = listOf(
                project.name, list.name, (item.position + 1).toString(), item.title,
                item.framing?.label ?: "", item.angle?.label ?: "", item.movement?.label ?: "",
                seconds(item.targetDurationMs), if (item.completed) "yes" else "no",
                s?.resolution?.label ?: "", s?.frameRate?.toString() ?: "", s?.shutterLabel ?: "",
                s?.iso?.toString() ?: "", s?.whiteBalanceK?.toString() ?: "", s?.nd?.filter?.name ?: "",
                s?.stabilization ?: "", item.notes,
            )
            appendLine(row.joinToString(",") { csvCell(it) })
        }
        if (camera != null) appendLine("# Camera: ${camera.name} (fixed aperture f/${camera.fixedAperture})")
    }

    fun markdown(project: Project, lists: List<ShotList>, camera: CameraProfile?): String = buildString {
        appendLine("# ${project.name}")
        if (project.description.isNotBlank()) appendLine("\n${project.description}")
        camera?.let { appendLine("\n**Camera:** ${it.name} — fixed f/${it.fixedAperture}, ${it.sensor}") }
        for (list in lists) {
            appendLine("\n## ${list.name}\n")
            appendLine("| # | Shot | Framing | Angle | Movement | Dur. | Settings | Done |")
            appendLine("|---|------|---------|-------|----------|------|----------|------|")
            for (item in list.items.sortedBy { it.position }) {
                val s = item.savedSettings
                val settings = s?.let { "${it.resolution.label} ${it.frameRate}fps ${it.shutterLabel} ISO${it.iso} ${it.whiteBalanceK}K" } ?: "—"
                appendLine("| ${item.position + 1} | ${item.title.replace("|", "/")} | ${item.framing?.label ?: "—"} | ${item.angle?.label ?: "—"} | ${item.movement?.label ?: "—"} | ${seconds(item.targetDurationMs).ifEmpty { "—" }}s | $settings | ${if (item.completed) "✅" else "⬜"} |")
                if (item.notes.isNotBlank()) appendLine("|   | _${item.notes.replace("\n", " ").replace("|", "/")}_ | | | | | | |")
            }
        }
        if (project.notes.isNotBlank()) appendLine("\n## Notes\n\n${project.notes}")
    }
}
