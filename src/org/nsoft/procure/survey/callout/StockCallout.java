package org.nsoft.procure.survey.callout;

import java.math.BigDecimal;
import java.util.Properties;

import org.adempiere.base.IColumnCallout;
import org.compiere.model.GridField;
import org.compiere.model.GridTab;
import org.compiere.model.MProduct;
import org.compiere.util.Env;
import org.nsoft.procure.survey.model.MWorkPlanLine;

/** Stok tersedia dan pembagian Qty = QtyStock + QtyBuy. */
public class StockCallout implements IColumnCallout {
	@Override
	public String start(Properties ctx, int windowNo, GridTab tab, GridField field, Object value, Object oldValue) {
		String column = field.getColumnName();
		BigDecimal qty = decimal(tab.getValue("Qty"));
		if (column.equals("QtyStock")) {
			tab.setValue("QtyBuy", qty.subtract(decimal(value)));
		} else if (column.equals("QtyBuy")) {
			tab.setValue("QtyStock", qty.subtract(decimal(value)));
		} else {
			Integer product = (Integer) tab.getValue("M_Product_ID");
			BigDecimal available = Env.ZERO;
			if (product != null && product > 0) {
				tab.setValue("C_UOM_ID", MProduct.get(ctx, product).getC_UOM_ID());
				available = MWorkPlanLine.available(product, Env.getContextAsInt(ctx, windowNo, "M_Warehouse_ID"), null);
			}
			tab.setValue("QtyAvailable", available);
			BigDecimal stock = available.max(Env.ZERO).min(qty);
			tab.setValue("QtyStock", stock);
			tab.setValue("QtyBuy", qty.subtract(stock));
		}
		return "";
	}

	private static BigDecimal decimal(Object value) {
		return value == null ? Env.ZERO : (BigDecimal) value;
	}
}
