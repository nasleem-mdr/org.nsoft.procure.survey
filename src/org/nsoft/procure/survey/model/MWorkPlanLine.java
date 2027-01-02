package org.nsoft.procure.survey.model;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.Properties;

import org.compiere.util.DB;

public class MWorkPlanLine extends NSPModel {
	private static final long serialVersionUID = 1L;
	public static final String TABLE = "NSP_WorkPlanLine";

	public MWorkPlanLine(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	public MWorkPlanLine(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	public MWorkPlanLine(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	@Override protected String tableName() { return TABLE; }

	/** On hand dikurangi reservasi penjualan/pemakaian di satu gudang. */
	public static BigDecimal available(int productId, int warehouseId, String trxName) {
		return DB.getSQLValueBDEx(trxName,
				"SELECT COALESCE((SELECT SUM(s.QtyOnHand) FROM M_StorageOnHand s JOIN M_Locator l"
				+ " ON (l.M_Locator_ID=s.M_Locator_ID) WHERE s.M_Product_ID=? AND l.M_Warehouse_ID=?),0)"
				+ " - COALESCE((SELECT SUM(r.Qty) FROM M_StorageReservation r WHERE r.M_Product_ID=?"
				+ " AND r.M_Warehouse_ID=? AND r.IsSOTrx='Y'),0) FROM AD_System",
				productId, warehouseId, productId, warehouseId);
	}

	private MWorkPlan parent() {
		return new MWorkPlan(getCtx(), num("NSP_WorkPlan_ID"), get_TrxName());
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		MWorkPlan plan = parent();
		check(!plan.yes("Processed"), "Rencana Kerja sudah diproses");
		forceProductUom();
		check(num("NSP_WorkPlanScope_ID") <= 0
				|| count("SELECT COUNT(*) FROM NSP_WorkPlanScope WHERE NSP_WorkPlanScope_ID=? AND NSP_WorkPlan_ID=?",
						num("NSP_WorkPlanScope_ID"), num("NSP_WorkPlan_ID")) == 1,
				"Ruang Lingkup harus dari Rencana Kerja yang sama");
		if (num("Line") == 0)
			set("Line", count("SELECT COALESCE(MAX(Line),0)+10 FROM NSP_WorkPlanLine WHERE NSP_WorkPlan_ID=?",
					num("NSP_WorkPlan_ID")));
		check(dec("Qty").signum() > 0, "Qty harus lebih dari nol");
		if (num("M_Product_ID") > 0 && (newRecord || is_ValueChanged("M_Product_ID")))
			set("QtyAvailable", available(num("M_Product_ID"), plan.num("M_Warehouse_ID"), get_TrxName()));
		if (is_ValueChanged("QtyBuy") && !is_ValueChanged("QtyStock"))
			set("QtyStock", dec("Qty").subtract(dec("QtyBuy")));
		set("QtyStock", dec("QtyStock"));
		set("QtyBuy", dec("Qty").subtract(dec("QtyStock")));
		check(dec("QtyStock").signum() >= 0 && dec("QtyBuy").signum() >= 0,
				"Qty Stok + Qty Beli harus sama dengan Qty, dan tidak boleh negatif");
		// peralatan boleh tersedia tanpa produk, misalnya alat milik sendiri
		check(dec("QtyStock").signum() == 0 || num("M_Product_ID") > 0 || "EQ".equals(str("NSP_ResourceType")),
				"Qty Stok material hanya untuk baris berproduk");
		return true;
	}

	@Override
	protected boolean beforeDelete() {
		check(!parent().yes("Processed"), "Rencana Kerja sudah diproses");
		return true;
	}
}
