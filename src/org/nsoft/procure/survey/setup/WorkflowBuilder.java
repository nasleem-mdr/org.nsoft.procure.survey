package org.nsoft.procure.survey.setup;

import java.util.Properties;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.model.MTable;
import org.compiere.util.DB;
import org.compiere.wf.MWFNode;
import org.compiere.wf.MWFNodeNext;
import org.compiere.wf.MWFResponsible;
import org.compiere.wf.MWorkflow;

/** Start -> Prepare -> Approval (Invoker) -> Complete. Workflow yang sudah ada tidak diubah. */
final class WorkflowBuilder {
	private WorkflowBuilder() {}

	static int create(Properties ctx, String trxName, MTable table, int isApprovedColumn) {
		String name = "Process_" + table.getTableName();
		int id = DB.getSQLValueEx(trxName, "SELECT MAX(AD_Workflow_ID) FROM AD_Workflow WHERE Value=?", name);
		if (id > 0)
			return id;

		MWorkflow wf = new MWorkflow(ctx, 0, trxName);
		wf.setValue(name);
		wf.setName(name);
		wf.setAD_Table_ID(table.getAD_Table_ID());
		wf.setWorkflowType("P");
		wf.setAccessLevel("3");
		wf.setEntityType("U");
		wf.setAuthor("nsoft");
		wf.setVersion(0);
		wf.setPublishStatus("R");
		wf.setDurationUnit("h");
		wf.saveEx();

		MWFNode start = node(wf, name + "_Start", "(Start)", "Z", 40);
		start.saveEx();
		MWFNode prepare = node(wf, name + "_Prepare", "Prepare", "D", 140);
		prepare.setDocAction("PR");
		prepare.saveEx();
		MWFNode approval = node(wf, name + "_Approval", "Approval Atasan", "C", 240);
		approval.setAD_Column_ID(isApprovedColumn);
		approval.setAD_WF_Responsible_ID(invoker(ctx, trxName));
		approval.saveEx();
		MWFNode complete = node(wf, name + "_Complete", "Complete", "D", 340);
		complete.setDocAction("CO");
		complete.saveEx();

		next(start, prepare);
		next(prepare, approval);
		next(approval, complete);

		wf.setAD_WF_Node_ID(start.getAD_WF_Node_ID());
		wf.saveEx();
		if (!wf.isValid())
			throw new AdempiereException("Workflow tidak valid: " + name + " " + wf.validate());
		return wf.getAD_Workflow_ID();
	}

	/** Responsible "Invoker" bawaan: tanpa user dan role. */
	private static int invoker(Properties ctx, String trxName) {
		int id = DB.getSQLValueEx(trxName, "SELECT MIN(AD_WF_Responsible_ID) FROM AD_WF_Responsible WHERE AD_Client_ID=0"
				+ " AND ResponsibleType='H' AND COALESCE(AD_User_ID,0)=0 AND COALESCE(AD_Role_ID,0)=0 AND IsActive='Y'");
		if (id > 0)
			return id;
		MWFResponsible resp = new MWFResponsible(ctx, 0, trxName);
		resp.setName("NSP Invoker");
		resp.setResponsibleType("H");
		resp.setEntityType("U");
		resp.saveEx();
		return resp.getAD_WF_Responsible_ID();
	}

	private static MWFNode node(MWorkflow wf, String value, String name, String action, int y) {
		MWFNode node = new MWFNode(wf, value, name);
		node.setAction(action);
		node.setEntityType("U");
		node.setXPosition(100);
		node.setYPosition(y);
		return node;
	}

	private static void next(MWFNode from, MWFNode to) {
		MWFNodeNext next = new MWFNodeNext(from, to.getAD_WF_Node_ID());
		next.setSeqNo(10);
		next.saveEx();
	}
}
