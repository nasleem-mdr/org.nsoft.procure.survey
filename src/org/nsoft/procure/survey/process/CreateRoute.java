package org.nsoft.procure.survey.process;

import org.compiere.process.SvrProcess;
import org.compiere.util.DB;
import org.nsoft.procure.survey.model.*;

/** Isi tab Jalur dari vendor pada penawaran (terpilih maupun pembanding). */
public class CreateRoute extends SvrProcess {
	@Override
	protected void prepare() {}

	@Override
	protected String doIt() {
		MSurvey survey = new MSurvey(getCtx(), getRecord_ID(), get_TrxName());
		int[] vendors = DB.getIDsEx(get_TrxName(),
				"SELECT q.C_BPartner_ID FROM NSP_SurveyQuote q JOIN NSP_SurveyLine l ON (l.NSP_SurveyLine_ID=q.NSP_SurveyLine_ID)"
				+ " WHERE l.NSP_Survey_ID=? AND q.IsActive='Y' AND l.IsNeedSurvey='Y' AND NOT EXISTS (SELECT 1 FROM NSP_SurveyRoute r"
				+ " WHERE r.NSP_Survey_ID=l.NSP_Survey_ID AND r.C_BPartner_ID=q.C_BPartner_ID)"
				+ " GROUP BY q.C_BPartner_ID ORDER BY MIN(l.Line)", survey.get_ID());
		for (int vendor : vendors) {
			MSurveyRoute route = new MSurveyRoute(getCtx(), 0, get_TrxName());
			route.set("AD_Org_ID", survey.getAD_Org_ID());
			route.set("NSP_Survey_ID", survey.get_ID());
			route.set("C_BPartner_ID", vendor);
			route.set("Address1", DB.getSQLValueStringEx(get_TrxName(),
					"SELECT TRIM(COALESCE(l.Address1,'') || ' ' || COALESCE(l.City,'')) FROM C_BPartner_Location b"
					+ " JOIN C_Location l ON (l.C_Location_ID=b.C_Location_ID) WHERE b.C_BPartner_ID=? AND b.IsActive='Y'"
					+ " ORDER BY b.C_BPartner_Location_ID FETCH FIRST 1 ROWS ONLY", vendor));
			route.set("VisitStatus", "PL");
			route.saveEx();
		}
		return vendors.length + " tujuan ditambahkan";
	}
}
