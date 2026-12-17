package com.sukisu.ultra.ui.screen.templateeditor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模板 ID 白名单正则（B 组导入校验复用）的最小单测：
 * 只放行字母开头的反向域名/下划线标识符，数字开头、空串、双点等一律拒绝。
 */
class TemplateEditorUtilsIdTest {

    @Test
    fun validIdentifiers_accepted() {
        assertTrue(isValidTemplateId("com.example"))
        assertTrue(isValidTemplateId("com_example"))
        assertTrue(isValidTemplateId("com.example_"))
        assertTrue(isValidTemplateId("a"))
    }

    @Test
    fun invalidIdentifiers_rejected() {
        assertFalse(isValidTemplateId(""))
        assertFalse(isValidTemplateId("123abc"))
        assertFalse(isValidTemplateId("com..example"))
        assertFalse(isValidTemplateId(".com.example"))
        assertFalse(isValidTemplateId("com example"))
        assertFalse(isValidTemplateId("com/example"))
        assertFalse(isValidTemplateId("-com"))
    }
}
