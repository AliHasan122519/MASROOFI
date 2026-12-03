package com.masroofi.app

import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File

/** Runs ~90 bank messages (formats taken from the public PennyWise parser test-suites, synthetic data) through our parser. */
class SaudiCorpusTest {
    @Test fun corpus() {
        val arr = Json.parseToJsonElement(File("src/test/resources/saudi_messages.json").readText()).jsonArray
        val p = TestTemplates.parser()
        var withAmt = 0; var amtOk = 0; var kindOk = 0; val bad = StringBuilder(); val sb = StringBuilder()
        for (e in arr) {
            val o = e.jsonObject; val body = o["m"]!!.jsonPrimitive.content; val exp = o["amt"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            val r = p.parse(TestTemplates.msg("AlRajhiBank", body))
            if (exp != null) {
                withAmt++
                val want = (exp.toBigDecimal() * 100.toBigDecimal()).toLong()
                if (r.amountHalalas == want) amtOk++ else bad.appendLine("AMT want=$want got=${r.amountHalalas} kind=${r.kind} :: ${body.replace("\n", " | ").take(110)}")
            }
            if (r.kind != null) kindOk++ else sb.appendLine("NOKIND :: ${body.replace("\n", " | ").take(110)} ${r.issues}")
        }
        val rep = "total=${arr.size} withExpectedAmount=$withAmt amountCorrect=$amtOk kindFound=$kindOk\n$bad\n$sb"
        File("build").mkdirs(); File("build/corpus-report.txt").writeText(rep); println("CORPUS\n$rep")
        org.junit.Assert.assertTrue("amounts correct $amtOk/$withAmt", amtOk >= withAmt * 95 / 100)
    }
}
