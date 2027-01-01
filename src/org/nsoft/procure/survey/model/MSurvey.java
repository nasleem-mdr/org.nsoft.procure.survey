package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.util.List;
import java.util.Properties;

import org.compiere.util.DB;

public class MSurvey extends NSPDocument {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_Survey";

	public MSurvey(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MSurvey(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MSurvey(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }
	@Override protected String lineTable() { return MSurveyLine.TABLE; }

	public List<MSurveyLine> getLines() {
		return children(MSurveyLine.TABLE, "NSP_Survey_ID", "Line");
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		if (newRecord && num("C_DocType_ID") <= 0) {
			int id = count("SELECT C_DocType_ID FROM C_DocType WHERE AD_Client_ID=? AND AD_Org_ID IN (0,?)"
					+ " AND DocBaseType='NSV' AND IsActive='Y' ORDER BY IsDefault DESC, AD_Org_ID DESC",
					getAD_Client_ID(), getAD_Org_ID());
			check(id > 0, "Document Type Survey belum ada: jalankan NSP Setup");
			set("C_DocType_ID", id);
		}
		check(newRecord || !is_ValueChanged("C_DocType_ID"), "Document Type tidak bisa diganti");
		return true;
	}

	@Override
	protected boolean beforeDelete() {
		super.beforeDelete();
		// lewat model agar baris yang sudah jadi FPB tetap terlindung
		for (MSurveyLine line : getLines())
			line.deleteEx(true);
		DB.executeUpdateEx("DELETE FROM NSP_SurveyRoute WHERE NSP_Survey_ID=?", new Object[] { get_ID() },
				get_TrxName());
		return true;
	}

	@Override
	protected String validateDocument() {
		List<MSurveyLine> lines = getLines();
		if (lines.isEmpty())
			return "Survey belum punya item";
		StringBuilder errors = new StringBuilder();
		for (MSurveyLine line : lines) {
			String error = line.notReadyReason();
			if (error != null && line.num("M_RequisitionLine_ID") == 0)
				errors.append("Baris ").append(line.num("Line")).append(": ").append(error).append("; ");
		}
		return errors.isEmpty() ? null : errors.toString();
	}

	@Override
	protected String validateUndo(boolean voiding) {
		// reactivate boleh: baris yang sudah jadi FPB tetap terkunci satu per satu
		return voiding && count("SELECT COUNT(*) FROM NSP_SurveyLine WHERE NSP_Survey_ID=?"
				+ " AND M_RequisitionLine_ID IS NOT NULL", get_ID()) > 0 ? "Void FPB terkait lebih dulu" : null;
	}
}
