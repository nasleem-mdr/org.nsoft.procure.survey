package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.util.Properties;
import java.util.Set;

/** Ruang lingkup dan identifikasi awal Rencana Kerja. */
public class MWorkPlanScope extends NSPModel {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_WorkPlanScope";

	public MWorkPlanScope(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MWorkPlanScope(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MWorkPlanScope(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	/** Diisi setelah Rencana Kerja Completed, terkunci setelah Close. */
	private static final Set<String> EVALUATION = Set.of("NSP_ResultStatus", "NSP_Realization", "NSP_FollowUp");

	@Override protected String tableName() { return TABLE; }

	private MWorkPlan parent() {
		return new MWorkPlan(getCtx(), num("NSP_WorkPlan_ID"), get_TrxName());
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		MWorkPlan plan = parent();
		boolean completed = "CO".equals(plan.getDocStatus());
		check(!plan.yes("Processed") || (completed && !newRecord), "Rencana Kerja sudah diproses");
		for (int i = 0; i < get_ColumnCount(); i++) {
			if (!is_ValueChanged(i))
				continue;
			if (EVALUATION.contains(get_ColumnName(i)))
				check(completed || get_Value(i) == null, "Evaluasi diisi setelah Rencana Kerja Completed");
			else
				check(!plan.yes("Processed"), "Setelah Completed hanya isian evaluasi yang bisa diubah");
		}
		check(newRecord || !is_ValueChanged("NSP_WorkPlan_ID"), "Rencana Kerja tidak bisa diganti");
		if (num("Line") == 0)
			set("Line", count("SELECT COALESCE(MAX(Line),0)+10 FROM NSP_WorkPlanScope WHERE NSP_WorkPlan_ID=?",
					num("NSP_WorkPlan_ID")));
		return true;
	}

	@Override
	protected boolean beforeDelete() {
		check(!parent().yes("Processed"), "Rencana Kerja sudah diproses");
		check(count("SELECT COUNT(*) FROM NSP_WorkPlanLine WHERE NSP_WorkPlanScope_ID=?", get_ID()) == 0,
				"Lingkup masih dipakai di baris Resource");
		return true;
	}
}
