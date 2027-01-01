package org.nsoft.procure.survey.callout;

import java.math.BigDecimal;
import java.util.Properties;

import org.adempiere.base.IColumnCallout;
import org.compiere.model.GridField;
import org.compiere.model.GridTab;
import org.compiere.util.DB;

/** Mengisi harga awal dari PO terakhir ke vendor yang sama (hanya bila harga masih kosong). */
public class PriceCallout implements IColumnCallout {
	@Override
	public String start(Properties ctx, int windowNo, GridTab tab, GridField field, Object value, Object oldValue) {
		Object price = tab.getValue("Price");
		if (!(value instanceof Integer vendor) || (price != null && ((BigDecimal) price).signum() != 0))
			return "";
		Object line = tab.getValue("NSP_SurveyLine_ID");
		if (line == null)
			return "";
		BigDecimal last = DB.getSQLValueBDEx(null,
				"SELECT ol.PriceActual FROM C_OrderLine ol JOIN C_Order o ON (o.C_Order_ID=ol.C_Order_ID)"
				+ " JOIN NSP_SurveyLine s ON (s.M_Product_ID=ol.M_Product_ID AND s.AD_Client_ID=ol.AD_Client_ID)"
				+ " WHERE s.NSP_SurveyLine_ID=? AND o.C_BPartner_ID=? AND o.IsSOTrx='N' AND o.DocStatus IN ('CO','CL')"
				+ " ORDER BY o.DateOrdered DESC, ol.C_OrderLine_ID DESC FETCH FIRST 1 ROWS ONLY",
				line, vendor);
		if (last != null)
			tab.setValue("Price", last);
		return "";
	}
}
