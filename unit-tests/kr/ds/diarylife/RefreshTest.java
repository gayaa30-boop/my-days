package kr.ds.diarylife;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
public class RefreshTest {
 @Test public void protectEdits() throws Exception {
  JSONObject original=new JSONObject().put("id","abc").put("text","원본").put("date_journal",1798401600123L);
  JSONObject local=JourneyImporter.convert(original,"journey_hash");
  assertTrue(JourneyImporter.unchanged(local,original));
  local.put("text","편집");assertFalse(JourneyImporter.unchanged(local,original));
  local.put("text","원본").put("modifiedAt",42);assertFalse(JourneyImporter.unchanged(local,original));
 }
 @Test public void migrationOnlyReplacesExactLegacyConversion()throws Exception{
  assertTrue(JourneyImporter.canReplaceLegacyText("첫 문단\n\n둘째 문단","첫 문단\n\n둘째 문단","첫 문단\n둘째 문단"));
  assertFalse(JourneyImporter.canReplaceLegacyText("직접 편집\n\n둘째 문단","첫 문단\n\n둘째 문단","첫 문단\n둘째 문단"));
  assertFalse(JourneyImporter.canReplaceLegacyText("첫 문단\n둘째 문단","첫 문단\n\n둘째 문단","첫 문단\n둘째 문단"));
  JSONObject original=new JSONObject().put("text","한 줄\n\n두 줄\n");
  JSONObject row=new JSONObject().put("journeyOriginal",original).put("text",original.getString("text"));
  assertFalse(JourneyImporter.normalizeImportedText(row));assertEquals(original.getString("text"),row.getString("text"));
 }
}
