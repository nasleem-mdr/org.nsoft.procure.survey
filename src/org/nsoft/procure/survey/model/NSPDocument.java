package org.nsoft.procure.survey.model;

import java.io.File;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.Properties;

import org.compiere.model.MClient;
import org.compiere.model.MSysConfig;
import org.compiere.process.DocAction;
import org.compiere.process.DocOptions;
import org.compiere.process.DocumentEngine;
import org.compiere.util.DB;

/** Dokumen dengan DocAction. Approval ditentukan AD_Workflow (node User Choice, responsible Invoker). */
public abstract class NSPDocument extends NSPModel implements DocAction, DocOptions {
	private static final long serialVersionUID = 1L;
	private String processMsg;

	protected NSPDocument(Properties ctx, int id, String trxName) { super(ctx, id, trxName); }
	protected NSPDocument(Properties ctx, String uuid, String trxName) { super(ctx, uuid, trxName); }
	protected NSPDocument(Properties ctx, ResultSet rs, String trxName) { super(ctx, rs, trxName); }

	/** null bila boleh diproses, selain itu pesan kesalahan. */
	protected abstract String validateDocument();
	/** null bila boleh di-void / reactivate. */
	protected abstract String validateUndo(boolean voiding);
	protected abstract String lineTable();
	/** null bila boleh di-Close, selain itu pesan kesalahan. */
	protected String validateClose() { return null; }
	/** Tabel anak yang ikut dikunci saat dokumen diproses. */
	protected List<String> childTables() { return List.of(lineTable()); }

	@Override
	protected boolean beforeSave(boolean newRecord) {
		super.beforeSave(newRecord);
		if (newRecord) {
			if (get_Value("DateDoc") == null)
				set("DateDoc", new Timestamp(System.currentTimeMillis()));
			set("DocStatus", STATUS_Drafted);
			set("DocAction", ACTION_Complete);
			set("Processed", false);
			set("IsApproved", false);
		}
		return true;
	}

	@Override
	protected boolean beforeDelete() {
		check(STATUS_Drafted.equals(getDocStatus()), "Hanya dokumen Draft yang boleh dihapus");
		return true;
	}

	@Override
	public boolean processIt(String action) throws Exception {
		processMsg = null;
		return new DocumentEngine(this, getDocStatus()).processIt(action, getDocAction());
	}

	@Override
	public String prepareIt() {
		processMsg = validateDocument();
		if (processMsg != null)
			return STATUS_Invalid;
		set("DocAction", ACTION_Complete);
		return STATUS_InProgress;
	}

	@Override
	public boolean approveIt() {
		set("IsApproved", true);
		return true;
	}

	@Override
	public boolean rejectIt() {
		set("IsApproved", false);
		return true;
	}

	@Override
	public String completeIt() {
		processMsg = validateDocument();
		if (processMsg != null)
			return STATUS_Invalid;
		if (!yes("IsApproved"))
			approveIt();
		lockLines(true);
		set("Processed", true);
		set("ProcessedOn", BigDecimal.valueOf(System.currentTimeMillis()));
		set("DocAction", ACTION_Close);
		return STATUS_Completed;
	}

	@Override
	public boolean voidIt() {
		processMsg = validateUndo(true);
		if (processMsg != null)
			return false;
		lockLines(true);
		set("Processed", true);
		set("DocAction", ACTION_None);
		return true;
	}

	@Override
	public boolean closeIt() {
		processMsg = validateClose();
		if (processMsg != null)
			return false;
		lockLines(true);
		set("Processed", true);
		set("DocAction", ACTION_None);
		return true;
	}

	@Override
	public boolean reActivateIt() {
		processMsg = validateUndo(false);
		if (processMsg != null)
			return false;
		lockLines(false);
		set("Processed", false);
		set("IsApproved", false);
		set("DocAction", ACTION_Complete);
		return true;
	}

	private void lockLines(boolean processed) {
		for (String table : childTables())
			DB.executeUpdateEx("UPDATE " + table + " SET Processed=? WHERE " + tableName() + "_ID=?",
					new Object[] { processed ? "Y" : "N", get_ID() }, get_TrxName());
	}

	@Override
	public int customizeValidActions(String docStatus, Object processing, String orderType, String isSOTrx,
			int AD_Table_ID, String[] docAction, String[] options, int index) {
		String[] valid = switch (docStatus) {
			case STATUS_Drafted, STATUS_Invalid -> new String[] { ACTION_Complete, ACTION_Prepare, ACTION_Void };
			case STATUS_InProgress, STATUS_Approved -> new String[] { ACTION_Complete, ACTION_Void };
			case STATUS_NotApproved -> new String[] { ACTION_Prepare, ACTION_Void };
			case STATUS_Completed -> new String[] { ACTION_Close, ACTION_ReActivate };
			default -> new String[0];
		};
		int i = 0;
		for (String action : valid)
			options[i++] = action;
		return i;
	}

	@Override public boolean unlockIt() { return true; }
	@Override public boolean invalidateIt() { set("DocAction", ACTION_Prepare); return true; }
	@Override public boolean reverseCorrectIt() { return false; }
	@Override public boolean reverseAccrualIt() { return false; }

	@Override public void setDocStatus(String status) { set("DocStatus", status); }
	@Override public String getDocStatus() { return str("DocStatus"); }
	@Override public String getDocAction() { return str("DocAction"); }
	@Override public String getDocumentNo() { return str("DocumentNo"); }
	@Override public String getSummary() { return getDocumentNo() + " " + str("Description"); }
	@Override public String getDocumentInfo() { return getDocumentNo(); }
	@Override public String getProcessMsg() { return processMsg; }
	@Override public int getDoc_User_ID() { return num("AD_User_ID"); }
	@Override public int getC_Currency_ID() { return MClient.get(getCtx(), getAD_Client_ID()).getC_Currency_ID(); }

	/**
	 * Dokumen ini tidak bernilai uang, sedangkan iDempiere langsung auto-approve bila nilainya 0.
	 * Nilai nominal membuat approver dicari lewat Supervisor sampai role dengan Approval Amount.
	 */
	@Override
	public BigDecimal getApprovalAmt() {
		return new BigDecimal(MSysConfig.getValue("NSP_APPROVAL_AMT", "1", getAD_Client_ID()));
	}

	@Override public File createPDF() { return null; }
}
