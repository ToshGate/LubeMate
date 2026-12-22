package app.lubemate.data

import app.lubemate.ui.searchRecords
import app.lubemate.work.ReminderWorker
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class NewFeaturesTest {
    @Test fun parsesExtraFieldDefinitions() {
        // formato de /api/extrafields com o cabeçalho culture-invariant
        val defs = Parse.extraFields("""[
          {"recordType":"GasRecord","extraFields":[{"name":"Posto","isRequired":true,"fieldType":"Text"},
                                                  {"name":"Octanas","isRequired":false,"fieldType":"Number"}]},
          {"recordType":"ServiceRecord","extraFields":[{"name":"Oficina","isRequired":"True","fieldType":"Location"}]},
          {"recordType":"NoteRecord","extraFields":[{"name":"x","isRequired":false,"fieldType":"Text"}]}]""")
        assertEquals(listOf(ExtraFieldDef("Posto", true, ExtraFieldType.Text), ExtraFieldDef("Octanas", false, ExtraFieldType.Number)),
            defs[RecordKind.FUEL])
        assertEquals(ExtraFieldDef("Oficina", true, ExtraFieldType.Location), defs[RecordKind.SERVICE]!!.single())
        assertFalse(defs.containsKey(RecordKind.ODOMETER))
    }

    @Test fun extraFieldValueUsesNumericType() {
        val j = ExtraFieldValue("Data da fatura", "2026-12-01", true, ExtraFieldType.Date).toJson()
        assertEquals(3, j.getInt("fieldType"))
        assertTrue(j.getBoolean("isRequired"))
    }

    @Test fun recordExtraFieldsFromServer() {
        val r = Parse.record(RecordKind.FUEL, JSONObject("""{"id":1,"date":"2026-12-01","odometer":100,"cost":10,
            "extraFields":[{"name":"Posto","value":"Posto A","isRequired":true,"fieldType":0}]}"""))
        assertEquals(ExtraFieldValue("Posto", "Posto A", true, ExtraFieldType.Text), r.extraFields.single())
    }

    @Test fun searchIgnoresCaseAndAccents() {
        Locale.setDefault(Locale.forLanguageTag("pt-PT"))
        fun rec(id: Int, desc: String, tags: String = "", notes: String = "", cost: Double = 0.0) =
            Record(RecordKind.SERVICE, id, "2026-11-10", "1000", desc, cost, notes, tags, raw = JSONObject())
        val list = listOf(rec(1, "Mudança de óleo"), rec(2, "Pneus dianteiros", tags = "inverno"),
            rec(3, "Revisão", notes = "Oficina Média", cost = 189.9))
        assertEquals(listOf(1), searchRecords(list, "OLEO", "€").map { it.id })
        assertEquals(listOf(2), searchRecords(list, "inverno pneus", "€").map { it.id })
        assertEquals(listOf(3), searchRecords(list, "oficina media", "€").map { it.id })
        assertEquals(listOf(3), searchRecords(list, "189,90", "€").map { it.id })
        assertEquals(listOf(3), searchRecords(list, "189.9", "€").map { it.id })
        assertEquals(3, searchRecords(list, "  ", "€").size)
        assertTrue(searchRecords(list, "travões", "€").isEmpty())
    }

    @Test fun notifiesOnlyWhenUrgencyRises() {
        val v = Vehicle(1, "2020", "Marca", "Modelo", "", "", false, false, "")
        fun r(id: Int, u: String) = Reminder(id, "R$id", u, "Date", "2026-12-20", "", "")
        // 1.ª verificação: urgente e em atraso notificam; em dia não
        val (first, s1) = ReminderWorker.toNotify(listOf(v to r(1, "Urgent"), v to r(2, "PastDue"), v to r(3, "NotUrgent")), emptyMap())
        assertEquals(listOf(1, 2), first.map { it.second.id })
        // 2.ª verificação igual: nada de novo
        val (second, s2) = ReminderWorker.toNotify(listOf(v to r(1, "Urgent"), v to r(2, "PastDue")), s1)
        assertTrue(second.isEmpty())
        // o 1 passa a muito urgente: volta a avisar
        val (third, _) = ReminderWorker.toNotify(listOf(v to r(1, "VeryUrgent"), v to r(2, "PastDue")), s2)
        assertEquals(listOf(1), third.map { it.second.id })
        // um lembrete resolvido sai do registo e, se voltar a ficar urgente, avisa de novo
        val (_, s4) = ReminderWorker.toNotify(listOf(v to r(2, "NotUrgent")), s2)
        assertFalse(s4.containsKey("1:2"))
    }

    @Test fun pendingOpRoundTrip() {
        val op = PendingOp(42, "record", "save", 3, RecordKind.FUEL, null, null,
            JSONObject().put("date", "2026-12-01").put("cost", 22.23).put("extraFields", JSONArray()),
            listOf(Attachment("a.jpg", "/documents/a.jpg")), listOf("content://app.lubemate.files/photos/IMG_1.jpg"),
            "Abastecimento", "2026-12-01", 22.23)
        val back = PendingOp.fromJson(JSONObject(op.toJson().toString()))
        assertEquals(op.copy(fields = back.fields), back)
        assertEquals(22.23, back.fields.getDouble("cost"), 1e-9)
        val rem = PendingOp(7, "reminder", "delete", 3, null, 9, null, JSONObject(), emptyList(), emptyList(), "x", "", 0.0)
        assertEquals(rem.copy(fields = JSONObject()).kind, PendingOp.fromJson(JSONObject(rem.toJson().toString())).kind)
        assertEquals(9, PendingOp.fromJson(JSONObject(rem.toJson().toString())).targetId)
    }
}
