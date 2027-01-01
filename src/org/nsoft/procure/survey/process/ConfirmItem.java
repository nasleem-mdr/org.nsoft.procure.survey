package org.nsoft.procure.survey.process;

import org.adempiere.exceptions.AdempiereException;
import org.compiere.process.SvrProcess;
import org.compiere.util.DB;
import org.nsoft.procure.survey.model.*;

/** Wakil departemen (atau pemohon) mengunci barang yang dipilih. */
public class ConfirmItem extends SvrProcess {
	@Override
	protected void prepare() {}

	@Override
	protected String doIt() {
		MSurveyLine line = new MSurveyLine(getCtx(), getRecord_ID(), get_TrxName());
		int user = getAD_User_ID();
		int requester = DB.getSQLValueEx(get_TrxName(), "SELECT w.AD_User_ID FROM NSP_WorkPlan w JOIN NSP_WorkPlanLine l"
				+ " ON (l.NSP_WorkPlan_ID=w.NSP_WorkPlan_ID) WHERE l.NSP_WorkPlanLine_ID=?", line.num("NSP_WorkPlanLine_ID"));
		if (user != line.parent().num("Representative_ID") && user != requester)
			throw new AdempiereException("Hanya wakil departemen atau pemohon yang boleh konfirmasi");
		if (line.num("M_Product_ID") <= 0 && line.num("C_Charge_ID") <= 0)
			throw new AdempiereException("Isi produk atau charge sebelum konfirmasi");
		if (line.yes("IsNeedSurvey") && line.selectedQuote() == null)
			throw new AdempiereException("Pilih penawaran sebelum konfirmasi");
		line.confirm(user);
		return "Item dikonfirmasi";
	}
}
