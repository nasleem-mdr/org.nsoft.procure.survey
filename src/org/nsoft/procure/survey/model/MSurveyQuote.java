package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.util.Properties;

import org.compiere.util.DB;
import org.compiere.util.Env;

public class MSurveyQuote extends NSPModel {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_SurveyQuote";

	public MSurveyQuote(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MSurveyQuote(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MSurveyQuote(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }

	private MSurveyLine line() {
		return new MSurveyLine(getCtx(), num("NSP_SurveyLine_ID"), get_TrxName());
	}

	/** true bila ada penawaran lain (harga > 0) yang lebih murah. */
	public boolean needsReason() {
		return count("SELECT COUNT(*) FROM NSP_SurveyQuote WHERE NSP_SurveyLine_ID=? AND NSP_SurveyQuote_ID<>?"
				+ " AND IsActive='Y' AND Price>0 AND Price<?", num("NSP_SurveyLine_ID"), get_ID(), dec("Price")) > 0;
	}

	private void checkEditable(MSurveyLine line) {
		check(!line.parent().yes("Processed"), "Survey sudah diproses");
		check(line.num("M_RequisitionLine_ID") == 0, "Baris sudah jadi FPB dan terkunci");
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		checkEditable(line());
		check(dec("Price").signum() >= 0, "Harga tidak boleh negatif");
		if (yes("IsSelected")) {
			check(!needsReason() || !str("SelectionReason").isEmpty(),
					"Bukan penawaran termurah: alasan pilihan wajib diisi");
			// satu penawaran terpilih per item: pilihan lama dilepas otomatis
			DB.executeUpdateEx("UPDATE NSP_SurveyQuote SET IsSelected='N', Updated=getDate(), UpdatedBy=?"
					+ " WHERE NSP_SurveyLine_ID=? AND NSP_SurveyQuote_ID<>? AND IsSelected='Y'",
					new Object[] { Env.getAD_User_ID(getCtx()), num("NSP_SurveyLine_ID"), get_ID() }, get_TrxName());
		}
		return true;
	}

	@Override
	protected boolean afterSave(boolean newRecord, boolean success) {
		if (success)
			line().refreshStatus();
		return success;
	}

	@Override
	protected boolean beforeDelete() {
		checkEditable(line());
		return true;
	}

	@Override
	protected boolean afterDelete(boolean success) {
		if (success)
			line().refreshStatus();
		return success;
	}
}
