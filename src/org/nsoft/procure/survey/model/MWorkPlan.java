package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.util.List;
import java.util.Properties;

public class MWorkPlan extends NSPDocument {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_WorkPlan";

	public MWorkPlan(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MWorkPlan(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MWorkPlan(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }
	@Override protected String lineTable() { return MWorkPlanLine.TABLE; }
	@Override protected List<String> childTables() { return List.of(MWorkPlanScope.TABLE, MWorkPlanLine.TABLE); }

	public List<MWorkPlanLine> getLines() {
		return children(MWorkPlanLine.TABLE, "NSP_WorkPlan_ID", "Line");
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		check(time("DateFrom") == null || time("DateTo") == null || !time("DateTo").before(time("DateFrom")),
				"Periode selesai tidak boleh sebelum periode mulai");
		check(newRecord || !is_ValueChanged("C_DocType_ID"), "Document Type tidak bisa diganti");
		return true;
	}

	@Override
	protected String validateDocument() {
		if (children(MWorkPlanScope.TABLE, "NSP_WorkPlan_ID", "Line").isEmpty())
			return "Ruang Lingkup / Identifikasi Awal belum diisi";
		return getLines().isEmpty() ? "Isi minimal satu baris Material & Sparepart atau Tools" : null;
	}

	@Override
	protected String validateClose() {
		if (count("SELECT COUNT(*) FROM NSP_WorkPlanScope WHERE NSP_WorkPlan_ID=? AND IsActive='Y'"
				+ " AND NSP_ResultStatus IS NULL", get_ID()) > 0)
			return "Isi Status Hasil di semua Ruang Lingkup sebelum Close";
		return count("SELECT COUNT(*) FROM NSP_WorkPlanScope WHERE NSP_WorkPlan_ID=? AND IsActive='Y'"
				+ " AND NSP_ResultStatus<>'TC' AND COALESCE(TRIM(NSP_Realization),'')=''", get_ID()) > 0
						? "Isi Realisasi / Penyebab untuk lingkup yang belum tercapai penuh" : null;
	}

	@Override
	protected String validateUndo(boolean voiding) {
		return count("SELECT COUNT(*) FROM NSP_SurveyLine sl JOIN NSP_Survey s ON (s.NSP_Survey_ID=sl.NSP_Survey_ID)"
				+ " JOIN NSP_WorkPlanLine w ON (w.NSP_WorkPlanLine_ID=sl.NSP_WorkPlanLine_ID)"
				+ " WHERE w.NSP_WorkPlan_ID=? AND sl.IsActive='Y' AND s.DocStatus NOT IN ('VO','RE')", get_ID()) > 0
						? "Baris Rencana Kerja sudah dipakai di Survey" : null;
	}
}
