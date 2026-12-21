package io.legado.app.localplus.localshelf.settings

import com.google.gson.annotations.SerializedName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * 本地书库配置的 JSON 字段名必须在 R8 混淆后保持稳定。
 *
 * 这两个 DTO 只被 Gson 反射读写；缺 [SerializedName] 时，release 映射变化会让旧配置
 * 在升级后解析成默认值，用户看到本地书库源与视图设置全部丢失。
 */
class LocalShelfSourceRepositorySerializationTest {

    @Test
    fun settingsJsonFieldsArePinnedBySerializedName() {
        assertPersistedFieldsPinned(LocalShelfSourceRepository.SettingsJson::class.java)
    }

    @Test
    fun sourceJsonFieldsArePinnedBySerializedName() {
        assertPersistedFieldsPinned(LocalShelfSourceRepository.SourceJson::class.java)
    }

    private fun assertPersistedFieldsPinned(clazz: Class<*>) {
        val fields = clazz.declaredFields.filterNot {
            it.isSynthetic || Modifier.isStatic(it.modifiers)
        }
        assertEquals("${clazz.simpleName} should have persisted fields", true, fields.isNotEmpty())
        fields.forEach { field ->
            val annotation = field.getAnnotation(SerializedName::class.java)
            assertNotNull("${clazz.simpleName}.${field.name} is missing @SerializedName", annotation)
            assertEquals("${clazz.simpleName}.${field.name}", field.name, annotation!!.value)
        }
    }
}
