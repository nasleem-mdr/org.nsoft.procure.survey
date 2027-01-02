package org.nsoft.procure.survey.factory;

import org.adempiere.base.IProcessFactory;
import org.compiere.process.ProcessCall;
import org.nsoft.procure.survey.process.*;
import org.nsoft.procure.survey.setup.NSPSetup;

public class NSPProcessFactory implements IProcessFactory {
	@Override
	public ProcessCall newProcessInstance(String className) {
		if (NSPSetup.class.getName().equals(className)) return new NSPSetup();
		if (CopyFromWorkPlan.class.getName().equals(className)) return new CopyFromWorkPlan();
		if (CopyToolTemplate.class.getName().equals(className)) return new CopyToolTemplate();
		if (ConfirmItem.class.getName().equals(className)) return new ConfirmItem();
		if (GenerateRequisition.class.getName().equals(className)) return new GenerateRequisition();
		if (CreateRoute.class.getName().equals(className)) return new CreateRoute();
		return null;
	}
}
