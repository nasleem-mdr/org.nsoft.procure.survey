package org.nsoft.procure.survey.model;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.Properties;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.MProduct;
import org.compiere.model.MTable;
import org.compiere.model.PO;
import org.compiere.model.POInfo;
import org.compiere.model.Query;
import org.compiere.util.DB;
import org.compiere.util.DisplayType;
import org.compiere.util.Env;

/** Dasar semua tabel NSP_ (tanpa generated X_ class). */
public abstract class NSPModel extends PO {
	private static final long serialVersionUID = 1L;

	protected NSPModel(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	protected NSPModel(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	protected NSPModel(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	/** Harus mengembalikan literal: dipanggil dari konstruktor PO. */
	protected abstract String tableName();

	@Override
	protected POInfo initPO(Properties ctx) {
		return POInfo.getPOInfo(ctx, MTable.getTable_ID(tableName()), null);
	}

	@Override
	protected int get_AccessLevel() { return 3; }

	public String str(String column) {
		Object v = get_Value(column);
		return v == null ? "" : v.toString().trim();
	}
	public int num(String column) { return get_ValueAsInt(column); }
	public boolean yes(String column) { return get_ValueAsBoolean(column); }
	public BigDecimal dec(String column) {
		Object v = get_Value(column);
		return v == null ? Env.ZERO : (BigDecimal) v;
	}
	public Timestamp time(String column) { return (Timestamp) get_Value(column); }
	public void set(String column, Object value) { set_ValueNoCheck(column, value); }

	public static void check(boolean ok, String message) {
		if (!ok)
			throw new AdempiereException(message);
	}

	protected int count(String sql, Object... params) {
		return DB.getSQLValueEx(get_TrxName(), sql, params);
	}

	protected <T extends PO> List<T> children(String table, String keyColumn, String orderBy) {
		return new Query(getCtx(), table, keyColumn + "=?", get_TrxName())
				.setParameters(get_ID()).setOnlyActiveRecords(true).setOrderBy(orderBy).list();
	}

	/** Produk selalu memakai UoM dasarnya: proses FPB -> PO bawaan tidak mengonversi UoM. */
	protected void forceProductUom() {
		if (num("M_Product_ID") > 0)
			set("C_UOM_ID", MProduct.get(getCtx(), num("M_Product_ID")).getC_UOM_ID());
	}

	@Override
	protected boolean beforeSave(boolean newRecord) {
		for (int i = 0; i < get_ColumnCount(); i++)
			if (p_info.getColumnDisplayType(i) == DisplayType.YesNo && get_Value(i) == null)
				set(get_ColumnName(i), false);
		return true;
	}
}
