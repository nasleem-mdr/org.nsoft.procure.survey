package org.nsoft.procure.survey.model;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.Properties;

import org.compiere.model.MProduct;
import org.compiere.model.Query;
import org.compiere.util.DB;
import org.compiere.util.Env;

public class MSurveyLine extends NSPModel {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_SurveyLine";
	public static final String STATUS_DRAFT = "DR", STATUS_SURVEYED = "SV", STATUS_CONFIRMED = "CF",
			STATUS_REQUISITIONED = "PR";

	/** true bila perubahan berasal dari proses Generate FPB / void FPB. */
	private boolean linking;

	public MSurveyLine(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MSurveyLine(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MSurveyLine(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }

	public MSurvey parent() {
		return new MSurvey(getCtx(), num("NSP_Survey_ID"), get_TrxName());
	}

	public MSurveyQuote selectedQuote() {
		return new Query(getCtx(), MSurveyQuote.TABLE, "NSP_SurveyLine_ID=? AND IsSelected='Y'", get_TrxName())
				.setParameters(get_ID()).setOnlyActiveRecords(true).first();
	}

	/** null bila baris siap dibuat FPB. */
	public String notReadyReason() {
		if (num("M_Product_ID") <= 0 && num("C_Charge_ID") <= 0)
			return "produk atau charge belum diisi";
		if (num("M_Product_ID") > 0
				&& num("C_UOM_ID") != MProduct.get(getCtx(), num("M_Product_ID")).getC_UOM_ID())
			return "UoM harus sama dengan UoM produk";
		MSurveyQuote quote = selectedQuote();
		if (quote == null && yes("IsNeedSurvey"))
			return "wajib survey: isi tab Penawaran dan pilih satu";
		if (quote != null && quote.dec("Price").signum() <= 0)
			return "harga penawaran terpilih harus lebih dari nol";
		if (quote != null && quote.needsReason() && quote.str("SelectionReason").isEmpty())
			return "bukan penawaran termurah, alasan pilihan wajib diisi";
		if (yes("IsNeedConfirm") && num("ConfirmedBy_ID") <= 0)
			return "belum dikonfirmasi wakil departemen";
		return null;
	}

	public void confirm(int userId) {
		set("ConfirmedBy_ID", userId);
		set("DateConfirmed", new Timestamp(System.currentTimeMillis()));
		saveEx();
	}

	/** Dipakai Generate FPB (id>0) dan pembukaan kembali saat FPB di-void (id=0). */
	public void linkRequisition(int requisitionLineId) {
		linking = true;
		set("M_RequisitionLine_ID", requisitionLineId > 0 ? requisitionLineId : null);
		saveEx();
		linking = false;
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		if (!linking) {
			check(!parent().yes("Processed"), "Survey sudah diproses");
			check(newRecord || num("M_RequisitionLine_ID") == 0, "Baris sudah jadi FPB dan terkunci");
			check(!(newRecord && num("M_RequisitionLine_ID") > 0), "FPB hanya diisi lewat proses");
		}
		if (num("Line") == 0)
			set("Line", count("SELECT COALESCE(MAX(Line),0)+10 FROM NSP_SurveyLine WHERE NSP_Survey_ID=?",
					num("NSP_Survey_ID")));
		if (num("M_Product_ID") > 0)
			set("C_Charge_ID", null);
		if (newRecord || is_ValueChanged("M_Product_ID"))
			forceProductUom();
		check(dec("Qty").signum() > 0, "Qty harus lebih dari nol");

		if (newRecord || is_ValueChanged("NSP_WorkPlanLine_ID")) {
			MWorkPlanLine source = new MWorkPlanLine(getCtx(), num("NSP_WorkPlanLine_ID"), get_TrxName());
			check(count("SELECT COUNT(*) FROM NSP_WorkPlanLine l JOIN NSP_WorkPlan w ON (w.NSP_WorkPlan_ID=l.NSP_WorkPlan_ID)"
					+ " WHERE l.NSP_WorkPlanLine_ID=? AND w.DocStatus='CO' AND w.AD_Client_ID=?",
					source.get_ID(), getAD_Client_ID()) == 1, "Rencana Kerja belum Completed");
			check(count("SELECT COUNT(*) FROM NSP_SurveyLine sl JOIN NSP_Survey s ON (s.NSP_Survey_ID=sl.NSP_Survey_ID)"
					+ " WHERE sl.NSP_WorkPlanLine_ID=? AND sl.NSP_SurveyLine_ID<>? AND sl.IsActive='Y'"
					+ " AND s.DocStatus NOT IN ('VO','RE')", source.get_ID(), get_ID()) == 0,
					"Baris rencana ini sudah ada di survey lain yang aktif");
			set("RequestedText", source.str("Description"));
			set("NSP_ResourceType", source.str("NSP_ResourceType"));
			// ditentukan perencana, bukan Purchasing
			set("IsNeedSurvey", source.yes("IsNeedSurvey"));
		}

		boolean productChanged = !newRecord && (is_ValueChanged("M_Product_ID") || is_ValueChanged("C_Charge_ID"));
		if (productChanged || (!newRecord && (is_ValueChanged("Qty") || is_ValueChanged("C_UOM_ID")))) {
			set("ConfirmedBy_ID", null);
			set("DateConfirmed", null);
		}
		if (productChanged) {
			set("IsNeedConfirm", true);
			DB.executeUpdateEx("UPDATE NSP_SurveyQuote SET IsSelected='N' WHERE NSP_SurveyLine_ID=?",
					new Object[] { get_ID() }, get_TrxName());
		}
		if (num("M_RequisitionLine_ID") > 0)
			set("LineStatus", STATUS_REQUISITIONED);
		else if (num("ConfirmedBy_ID") > 0)
			set("LineStatus", STATUS_CONFIRMED);
		else
			set("LineStatus", !newRecord && selectedQuote() != null ? STATUS_SURVEYED : STATUS_DRAFT);
		return true;
	}

	@Override
	protected boolean beforeDelete() {
		check(!parent().yes("Processed"), "Survey sudah diproses");
		check(num("M_RequisitionLine_ID") == 0, "Baris sudah jadi FPB dan terkunci");
		List<MSurveyQuote> quotes = children(MSurveyQuote.TABLE, "NSP_SurveyLine_ID", "NSP_SurveyQuote_ID");
		for (MSurveyQuote quote : quotes)
			DB.executeUpdateEx("DELETE FROM NSP_SurveyQuote WHERE NSP_SurveyQuote_ID=?",
					new Object[] { quote.get_ID() }, get_TrxName());
		return true;
	}

	/** Perbarui LineStatus setelah penawaran berubah. */
	void refreshStatus() {
		if (num("M_RequisitionLine_ID") == 0 && num("ConfirmedBy_ID") <= 0)
			DB.executeUpdateEx("UPDATE NSP_SurveyLine SET LineStatus=?, Updated=getDate(), UpdatedBy=?"
					+ " WHERE NSP_SurveyLine_ID=?", new Object[] { selectedQuote() != null ? STATUS_SURVEYED
							: STATUS_DRAFT, Env.getAD_User_ID(getCtx()), get_ID() }, get_TrxName());
	}
}
