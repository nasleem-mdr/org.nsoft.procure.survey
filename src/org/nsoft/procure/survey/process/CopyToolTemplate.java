package org.nsoft.procure.survey.process;

import java.math.BigDecimal;
import java.util.List;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.PO;
import org.compiere.model.Query;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;
import org.compiere.util.DB;
import org.nsoft.procure.survey.model.*;

/** Ambil Tools: salin alat dari template ke tab Tools; dianggap tersedia sampai Qty Beli diisi. */
public class CopyToolTemplate extends SvrProcess {
	private String templateIds = "";
	private int scopeId;

	@Override
	protected void prepare() {
		for (ProcessInfoParameter p : getParameter()) {
			if (p.getParameter() == null)
				continue;
			if ("NSP_ToolTemplate_ID".equals(p.getParameterName()))
				templateIds = p.getParameter().toString();
			else if ("NSP_WorkPlanScope_ID".equals(p.getParameterName()))
				scopeId = p.getParameterAsInt();
		}
	}

	@Override
	protected String doIt() {
		MWorkPlan plan = new MWorkPlan(getCtx(), getRecord_ID(), get_TrxName());
		if (plan.yes("Processed"))
			throw new AdempiereException("Rencana Kerja sudah diproses");
		int added = 0, skipped = 0;
		for (String text : templateIds.split(",")) {
			if (!text.trim().matches("\\d+"))
				continue;
			List<PO> tools = new Query(getCtx(), "NSP_ToolTemplateLine", "NSP_ToolTemplate_ID=?", get_TrxName())
					.setParameters(Integer.parseInt(text.trim())).setOnlyActiveRecords(true).setClient_ID()
					.setOrderBy("Line").list();
			for (PO tool : tools) {
				String name = tool.get_ValueAsString("NSP_ToolName");
				int productId = tool.get_ValueAsInt("M_Product_ID");
				// alat yang sama tidak digandakan, jadi aman dijalankan ulang
				if (DB.getSQLValueEx(get_TrxName(), "SELECT COUNT(*) FROM NSP_WorkPlanLine WHERE NSP_WorkPlan_ID=?"
						+ " AND NSP_ResourceType='EQ' AND IsActive='Y' AND UPPER(Description)=UPPER(?)"
						+ " AND COALESCE(M_Product_ID,0)=?", plan.get_ID(), name, productId) > 0) {
					skipped++;
					continue;
				}
				BigDecimal qty = (BigDecimal) tool.get_Value("Qty");
				MWorkPlanLine line = new MWorkPlanLine(getCtx(), 0, get_TrxName());
				line.set("AD_Org_ID", plan.getAD_Org_ID());
				line.set("NSP_WorkPlan_ID", plan.get_ID());
				line.set("NSP_ResourceType", "EQ");
				if (scopeId > 0)
					line.set("NSP_WorkPlanScope_ID", scopeId);
				line.set("Description", name);
				if (productId > 0)
					line.set("M_Product_ID", productId);
				line.set("C_UOM_ID", tool.get_ValueAsInt("C_UOM_ID"));
				line.set("Qty", qty);
				line.set("QtyStock", qty);
				line.set("QtyBuy", BigDecimal.ZERO);
				line.saveEx();
				added++;
			}
		}
		if (added + skipped == 0)
			throw new AdempiereException("Template belum berisi alat");
		return added + " alat ditambahkan, " + skipped + " sudah ada";
	}
}
