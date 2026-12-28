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
}
