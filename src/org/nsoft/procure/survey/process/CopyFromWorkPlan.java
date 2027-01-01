package org.nsoft.procure.survey.process;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.stream.Collectors;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.MClient;
import org.compiere.model.MOrderLine;
import org.compiere.model.MProduct;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;
import org.compiere.util.DB;
import org.nsoft.procure.survey.model.*;

/** Ambil dari Rencana Kerja: satu item survey per baris dengan QtyBuy > 0. */
public class CopyFromWorkPlan extends SvrProcess {
	private String workPlanIds = "";
	private int currencyId;

	@Override
	protected void prepare() {
		for (ProcessInfoParameter p : getParameter())
			if ("NSP_WorkPlan_ID".equals(p.getParameterName()) && p.getParameter() != null)
				workPlanIds = p.getParameter().toString();
	}

	@Override
	protected String doIt() {
		MSurvey survey = new MSurvey(getCtx(), getRecord_ID(), get_TrxName());
		if (survey.yes("Processed"))
			throw new AdempiereException("Survey sudah diproses");
		currencyId = MClient.get(getCtx(), survey.getAD_Client_ID()).getC_Currency_ID();
		// hanya angka yang lolos ke SQL
		String selected = Arrays.stream(workPlanIds.split(",")).map(String::trim).filter(s -> s.matches("\\d+"))
				.collect(Collectors.joining(","));
		if (selected.isEmpty())
			throw new AdempiereException("Pilih minimal satu Rencana Kerja");
		int[] ids = DB.getIDsEx(get_TrxName(),
				"SELECT l.NSP_WorkPlanLine_ID FROM NSP_WorkPlanLine l JOIN NSP_WorkPlan w ON (w.NSP_WorkPlan_ID=l.NSP_WorkPlan_ID)"
				+ " WHERE w.DocStatus='CO' AND l.IsActive='Y' AND l.QtyBuy>0 AND w.AD_Client_ID=?"
				+ " AND w.NSP_WorkPlan_ID IN (" + selected + ") AND NOT EXISTS (SELECT 1 FROM NSP_SurveyLine sl"
				+ " JOIN NSP_Survey s ON (s.NSP_Survey_ID=sl.NSP_Survey_ID) WHERE sl.NSP_WorkPlanLine_ID=l.NSP_WorkPlanLine_ID"
				+ " AND sl.IsActive='Y' AND s.DocStatus NOT IN ('VO','RE')) ORDER BY w.PriorityRule, w.DateDoc, l.Line",
				survey.getAD_Client_ID());
		if (ids.length == 0)
			throw new AdempiereException("Tidak ada baris yang bisa diambil: Rencana Kerja harus Completed,"
					+ " Qty Beli > 0, dan belum ada di survey lain");
		int quoted = 0;
		for (int id : ids) {
			MWorkPlanLine source = new MWorkPlanLine(getCtx(), id, get_TrxName());
			MSurveyLine line = new MSurveyLine(getCtx(), 0, get_TrxName());
			line.set("AD_Org_ID", survey.getAD_Org_ID());
			line.set("NSP_Survey_ID", survey.get_ID());
			line.set("NSP_WorkPlanLine_ID", id);
			if (source.num("M_Product_ID") > 0)
				line.set("M_Product_ID", source.num("M_Product_ID"));
			line.set("C_UOM_ID", source.num("C_UOM_ID"));
			line.set("Qty", source.dec("QtyBuy"));
			line.set("IsNeedConfirm", source.num("M_Product_ID") <= 0);
			line.saveEx();
			if (!line.yes("IsNeedSurvey") && line.num("M_Product_ID") > 0) {
				if (addDefaultQuote(line))
					quoted++;
				else
					addLog("Penawaran otomatis tidak dibuat (belum ada harga/vendor): "
							+ MProduct.get(getCtx(), line.num("M_Product_ID")).getName());
			}
		}
		return ids.length + " item ditambahkan, " + quoted + " penawaran otomatis";
	}

	/** Penawaran terpilih dari PO terakhir; bila belum ada PO, PriceStd price list pembelian + vendor produk. */
	private boolean addDefaultQuote(MSurveyLine line) {
		int productId = line.num("M_Product_ID");
		int vendorId = 0;
		BigDecimal price = null;
		int orderLineId = DB.getSQLValueEx(get_TrxName(),
				"SELECT ol.C_OrderLine_ID FROM C_OrderLine ol JOIN C_Order o ON (o.C_Order_ID=ol.C_Order_ID)"
				+ " WHERE ol.M_Product_ID=? AND ol.AD_Client_ID=? AND o.IsSOTrx='N' AND o.DocStatus IN ('CO','CL')"
				+ " AND o.C_Currency_ID=? AND ol.PriceActual>0"
				+ " ORDER BY o.DateOrdered DESC, ol.C_OrderLine_ID DESC FETCH FIRST 1 ROWS ONLY",
				productId, line.getAD_Client_ID(), currencyId);
		if (orderLineId > 0) {
			MOrderLine last = new MOrderLine(getCtx(), orderLineId, get_TrxName());
			vendorId = last.getParent().getC_BPartner_ID();
			price = last.getPriceActual();
		} else {
			vendorId = DB.getSQLValueEx(get_TrxName(),
					"SELECT C_BPartner_ID FROM M_Product_PO WHERE M_Product_ID=? AND AD_Client_ID=? AND IsActive='Y'"
					+ " ORDER BY IsCurrentVendor DESC, C_BPartner_ID FETCH FIRST 1 ROWS ONLY",
					productId, line.getAD_Client_ID());
			price = DB.getSQLValueBDEx(get_TrxName(),
					"SELECT pp.PriceStd FROM M_ProductPrice pp"
					+ " JOIN M_PriceList_Version v ON (v.M_PriceList_Version_ID=pp.M_PriceList_Version_ID)"
					+ " JOIN M_PriceList p ON (p.M_PriceList_ID=v.M_PriceList_ID)"
					+ " WHERE pp.M_Product_ID=? AND p.AD_Client_ID=? AND p.C_Currency_ID=? AND p.IsSOPriceList='N'"
					+ " AND p.IsActive='Y' AND v.IsActive='Y' AND pp.IsActive='Y' AND v.ValidFrom<=getDate()"
					+ " AND pp.PriceStd>0 ORDER BY p.IsDefault DESC, v.ValidFrom DESC FETCH FIRST 1 ROWS ONLY",
					productId, line.getAD_Client_ID(), currencyId);
		}
		if (vendorId <= 0 || price == null || price.signum() <= 0)
			return false;
		MSurveyQuote quote = new MSurveyQuote(getCtx(), 0, get_TrxName());
		quote.set("AD_Org_ID", line.getAD_Org_ID());
		quote.set("NSP_SurveyLine_ID", line.get_ID());
		quote.set("C_BPartner_ID", vendorId);
		quote.set("Price", price);
		quote.set("IsSelected", true);
		quote.saveEx();
		return true;
	}
}
