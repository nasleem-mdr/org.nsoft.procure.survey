package org.nsoft.procure.survey.factory;

import java.sql.ResultSet;
import java.util.Properties;

import org.adempiere.base.IModelFactory;
import org.compiere.model.PO;
import org.compiere.util.Env;
import org.nsoft.procure.survey.model.*;

public class NSPModelFactory implements IModelFactory {
	@Override
	public Class<?> getClass(String tableName) {
		return switch (tableName) {
			case MWorkPlan.TABLE -> MWorkPlan.class;
			case MWorkPlanLine.TABLE -> MWorkPlanLine.class;
			case MWorkPlanScope.TABLE -> MWorkPlanScope.class;
			case MSurvey.TABLE -> MSurvey.class;
			case MSurveyLine.TABLE -> MSurveyLine.class;
			case MSurveyQuote.TABLE -> MSurveyQuote.class;
			case MSurveyRoute.TABLE -> MSurveyRoute.class;
			default -> null;
		};
	}

	@Override
	public PO getPO(String tableName, int id, String trxName) {
		Properties ctx = Env.getCtx();
		return switch (tableName) {
			case MWorkPlan.TABLE -> new MWorkPlan(ctx, id, trxName);
			case MWorkPlanLine.TABLE -> new MWorkPlanLine(ctx, id, trxName);
			case MWorkPlanScope.TABLE -> new MWorkPlanScope(ctx, id, trxName);
			case MSurvey.TABLE -> new MSurvey(ctx, id, trxName);
			case MSurveyLine.TABLE -> new MSurveyLine(ctx, id, trxName);
			case MSurveyQuote.TABLE -> new MSurveyQuote(ctx, id, trxName);
			case MSurveyRoute.TABLE -> new MSurveyRoute(ctx, id, trxName);
			default -> null;
		};
	}

	@Override
	public PO getPO(String tableName, String uuid, String trxName) {
		Properties ctx = Env.getCtx();
		return switch (tableName) {
			case MWorkPlan.TABLE -> new MWorkPlan(ctx, uuid, trxName);
			case MWorkPlanLine.TABLE -> new MWorkPlanLine(ctx, uuid, trxName);
			case MWorkPlanScope.TABLE -> new MWorkPlanScope(ctx, uuid, trxName);
			case MSurvey.TABLE -> new MSurvey(ctx, uuid, trxName);
			case MSurveyLine.TABLE -> new MSurveyLine(ctx, uuid, trxName);
			case MSurveyQuote.TABLE -> new MSurveyQuote(ctx, uuid, trxName);
			case MSurveyRoute.TABLE -> new MSurveyRoute(ctx, uuid, trxName);
			default -> null;
		};
	}

	@Override
	public PO getPO(String tableName, ResultSet rs, String trxName) {
		Properties ctx = Env.getCtx();
		return switch (tableName) {
			case MWorkPlan.TABLE -> new MWorkPlan(ctx, rs, trxName);
			case MWorkPlanLine.TABLE -> new MWorkPlanLine(ctx, rs, trxName);
			case MWorkPlanScope.TABLE -> new MWorkPlanScope(ctx, rs, trxName);
			case MSurvey.TABLE -> new MSurvey(ctx, rs, trxName);
			case MSurveyLine.TABLE -> new MSurveyLine(ctx, rs, trxName);
			case MSurveyQuote.TABLE -> new MSurveyQuote(ctx, rs, trxName);
			case MSurveyRoute.TABLE -> new MSurveyRoute(ctx, rs, trxName);
			default -> null;
		};
	}
}
