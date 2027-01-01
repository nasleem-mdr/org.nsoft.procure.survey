package org.nsoft.procure.survey.factory;

import org.adempiere.base.IColumnCallout;
import org.adempiere.base.IColumnCalloutFactory;
import org.nsoft.procure.survey.callout.*;
import org.nsoft.procure.survey.model.*;

public class NSPCalloutFactory implements IColumnCalloutFactory {
	@Override
	public IColumnCallout[] getColumnCallouts(String tableName, String columnName) {
		if (MWorkPlanLine.TABLE.equals(tableName) && (columnName.equals("M_Product_ID")
				|| columnName.equals("Qty") || columnName.equals("QtyStock") || columnName.equals("QtyBuy")))
			return new IColumnCallout[] { new StockCallout() };
		if (MSurveyLine.TABLE.equals(tableName) && columnName.equals("M_Product_ID"))
			return new IColumnCallout[] { new ProductUomCallout() };
		if (MSurveyQuote.TABLE.equals(tableName) && columnName.equals("C_BPartner_ID"))
			return new IColumnCallout[] { new PriceCallout() };
		return new IColumnCallout[0];
	}
}
