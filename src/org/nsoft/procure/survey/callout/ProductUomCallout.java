package org.nsoft.procure.survey.callout;

import java.util.Properties;

import org.adempiere.base.IColumnCallout;
import org.compiere.model.GridField;
import org.compiere.model.GridTab;
import org.compiere.model.MProduct;

public class ProductUomCallout implements IColumnCallout {
	@Override
	public String start(Properties ctx, int windowNo, GridTab tab, GridField field, Object value, Object oldValue) {
		if (value instanceof Integer id && id > 0) {
			tab.setValue("C_UOM_ID", MProduct.get(ctx, id).getC_UOM_ID());
			tab.setValue("C_Charge_ID", null);
		}
		return "";
	}
}
