package org.nsoft.procure.survey.process;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.MDocType;
import org.compiere.model.MRequisition;
import org.compiere.model.MRequisitionLine;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;
import org.compiere.util.DB;
import org.compiere.util.TimeUtil;
import org.nsoft.procure.survey.model.*;

/** M_Requisition (Draft) per organisasi, departemen (Activity) dan gudang dari item yang siap. */
public class GenerateRequisition extends SvrProcess {
	private record Group(int orgId, int activityId, int warehouseId) {}
	private record Item(MSurveyLine line, MWorkPlan plan) {}

	private int priceListId;

	@Override
	protected void prepare() {
		for (ProcessInfoParameter p : getParameter())
			if ("M_PriceList_ID".equals(p.getParameterName()) && p.getParameter() != null)
				priceListId = p.getParameterAsInt();
	}

	@Override
	protected String doIt() {
		MSurvey survey = new MSurvey(getCtx(), getRecord_ID(), get_TrxName());
		// kunci header: dua klik bersamaan tidak boleh menghasilkan FPB ganda
		DB.getSQLValueEx(get_TrxName(), "SELECT NSP_Survey_ID FROM NSP_Survey WHERE NSP_Survey_ID=? FOR UPDATE",
				survey.get_ID());
		if (!"CO".equals(survey.getDocStatus()))
			throw new AdempiereException("Survey harus Completed");
		if (priceListId <= 0)
			priceListId = DB.getSQLValueEx(get_TrxName(), "SELECT M_PriceList_ID FROM M_PriceList WHERE AD_Client_ID=?"
					+ " AND IsSOPriceList='N' AND IsActive='Y' ORDER BY IsDefault DESC, M_PriceList_ID", getAD_Client_ID());
		if (priceListId <= 0)
			throw new AdempiereException("Price List pembelian belum ada");

		Map<Group, List<Item>> groups = new LinkedHashMap<>();
		for (MSurveyLine line : survey.getLines()) {
			if (line.num("M_RequisitionLine_ID") > 0 || line.notReadyReason() != null)
				continue;
			MWorkPlanLine source = new MWorkPlanLine(getCtx(), line.num("NSP_WorkPlanLine_ID"), get_TrxName());
			MWorkPlan plan = new MWorkPlan(getCtx(), source.num("NSP_WorkPlan_ID"), get_TrxName());
			groups.computeIfAbsent(new Group(plan.getAD_Org_ID(), plan.num("C_Activity_ID"),
					plan.num("M_Warehouse_ID")), k -> new ArrayList<>()).add(new Item(line, plan));
		}
		if (groups.isEmpty())
			throw new AdempiereException("Tidak ada item yang siap dibuat FPB");

		int docTypeId = 0;
		for (MDocType type : MDocType.getOfDocBaseType(getCtx(), MDocType.DOCBASETYPE_PurchaseRequisition))
			if (docTypeId == 0 || type.isDefault())
				docTypeId = type.getC_DocType_ID();
		Timestamp today = TimeUtil.getDay(System.currentTimeMillis());

		for (Map.Entry<Group, List<Item>> entry : groups.entrySet()) {
			Group group = entry.getKey();
			MWorkPlan first = entry.getValue().get(0).plan();
			Timestamp required = null;
			String priority = MRequisition.PRIORITYRULE_Minor;
			for (Item item : entry.getValue()) {
				Timestamp from = item.plan().time("DateFrom");
				if (from != null && (required == null || from.before(required)))
					required = from;
				// kode prioritas: 1 Urgent ... 9 Minor
				if (!item.plan().str("PriorityRule").isEmpty() && item.plan().str("PriorityRule").compareTo(priority) < 0)
					priority = item.plan().str("PriorityRule");
			}
			MRequisition requisition = new MRequisition(getCtx(), 0, get_TrxName());
			requisition.setAD_Org_ID(group.orgId());
			requisition.setAD_User_ID(first.num("AD_User_ID"));
			requisition.setM_Warehouse_ID(group.warehouseId());
			requisition.setM_PriceList_ID(priceListId);
			requisition.setC_DocType_ID(docTypeId);
			requisition.setPriorityRule(priority);
			requisition.setDateDoc(today);
			requisition.setDateRequired(required == null || required.before(today) ? today : required);
			requisition.setDescription("Survey " + survey.getDocumentNo() + " / RK " + first.getDocumentNo());
			requisition.saveEx();

			for (Item item : entry.getValue()) {
				MSurveyLine line = item.line();
				MSurveyQuote quote = line.selectedQuote();
				MRequisitionLine target = new MRequisitionLine(requisition);
				if (line.num("M_Product_ID") > 0)
					target.setM_Product_ID(line.num("M_Product_ID"));
				else
					target.setC_Charge_ID(line.num("C_Charge_ID"));
				target.setC_UOM_ID(line.num("C_UOM_ID"));
				target.setQty(line.dec("Qty"));
				// tanpa penawaran (tidak wajib survey): harga diambil dari price list oleh iDempiere
				if (quote != null) {
					target.setC_BPartner_ID(quote.num("C_BPartner_ID"));
					target.setPriceActual(quote.dec("Price")); // tidak nol: price list tidak menimpa
				}
				target.setDescription(line.str("RequestedText"));
				target.saveEx();
				line.linkRequisition(target.getM_RequisitionLine_ID());
			}
			addBufferLog(requisition.get_ID(), null, null, "FPB " + requisition.getDocumentNo(),
					MRequisition.Table_ID, requisition.get_ID());
		}
		return groups.size() + " FPB dibuat (status Draft)";
	}
}
