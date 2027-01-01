package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.util.Properties;

/** Jalur tetap boleh diisi setelah Survey Completed (realisasi jam dan status kunjungan). */
public class MSurveyRoute extends NSPModel {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_SurveyRoute";

	public MSurveyRoute(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MSurveyRoute(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MSurveyRoute(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		check(num("C_BPartner_ID") > 0 || !str("LocationName").isEmpty(), "Isi Vendor atau Nama Lokasi");
		if (num("SeqNo") == 0)
			set("SeqNo", count("SELECT COALESCE(MAX(SeqNo),0)+10 FROM NSP_SurveyRoute WHERE NSP_Survey_ID=?",
					num("NSP_Survey_ID")));
		return true;
	}
}
