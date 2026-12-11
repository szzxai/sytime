package cn.szzxai.sytime.android.features.campus

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CampusIndoorTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun loadBundledScene(): CampusSceneData {
        val candidates = listOf(
            File("src/main/assets/CampusScene.json"),
            File("app/src/main/assets/CampusScene.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("CampusScene.json not found in ${candidates.map { it.absolutePath }}")
        return json.decodeFromString(CampusSceneData.serializer(), file.readText())
    }

    @Test
    fun experimentalUpperTiersUseThicknessNotDoubleHeight() {
        val scene = loadBundledScene()
        val sanyuan = scene.experimental.filter { it.place == "sanyuan" && it.building }
        assertTrue("sanyuan experimental shapes present", sanyuan.isNotEmpty())
        for (shape in sanyuan) {
            assertTrue(
                "top elevation ${shape.base + shape.height} should stay under 46.0 scene units",
                shape.base + shape.height < 46.0,
            )
        }
    }

    @Test
    fun indoorBuildingCompilesAllFloorsAndCutawaySegments() {
        val scene = loadBundledScene()
        val plan = scene.indoors["sanyuan"]
        assertNotNull("sanyuan indoor plan exported", plan)
        assertEquals(listOf("1F", "3F", "4F"), plan!!.floors.map { it.code })
        assertEquals(listOf(30, 30, 27), plan.floors.map { it.spaces.size })

        val compiled = CompiledCampusScene.compile(scene)
        assertTrue("sanyuan block separated for indoor hiding", "sanyuan" in compiled.indoorBuildingBlocks3D)
        for (floor in plan.floors) {
            val floor3d = compiled.compiledIndoorFloor("sanyuan", floor.level, is2D = false)
            assertNotNull("3D indoor floor ${floor.code}", floor3d)
            assertTrue("3D floor ${floor.code} has geometry", floor3d!!.staticVerts.isNotEmpty())
            assertTrue("3D floor ${floor.code} has cutaway walls", floor3d.exteriorSegments.isNotEmpty())
            assertEquals(floor.spaces.size, floor3d.roomHighlightVerts.size)

            val floor2d = compiled.compiledIndoorFloor("sanyuan", floor.level, is2D = true)
            assertNotNull("2D indoor floor ${floor.code}", floor2d)
            assertTrue("2D floor ${floor.code} has geometry", floor2d!!.staticVerts.isNotEmpty())
        }
    }
}
