package com.fadetechs.conviene.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fadetechs.conviene.billing.Plan

@Composable internal fun PremiumPlanCard(plan: Plan, savingsPercent: Int?, enabled: Boolean, onSelect: () -> Unit) {
    val annual = plan.offer.basePlanId == "annual"
    val accent = if(annual) AppColors.green else AppColors.cream
    Card(Modifier.fillMaxWidth().testTag("premium_plan_${plan.offer.basePlanId}"), shape=RoundedCornerShape(8.dp),
        border=BorderStroke(if(annual) 2.dp else 1.dp, if(annual) AppColors.green else AppColors.line),
        colors=CardDefaults.cardColors(containerColor=AppColors.panel)) {
        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(annual) Text("{ RECOMENDADO }",color=accent,style=MaterialTheme.typography.labelLarge)
            Text("Plan ${plan.title.lowercase()}",style=MaterialTheme.typography.titleLarge)
            Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Text(plan.headlinePrice,style=if(annual) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displayMedium,
                    fontWeight=FontWeight.Bold,color=AppColors.cream)
                Text(listOf(plan.phases.firstOrNull()?.currencyCode.orEmpty(),plan.headlinePeriod).filter { it.isNotBlank() }.joinToString(" · "),
                    style=MaterialTheme.typography.titleMedium,color=AppColors.cream)
            }
            if(annual && savingsPercent!=null) {
                Text("Ahorra $savingsPercent% frente a 12 pagos mensuales",color=accent,style=MaterialTheme.typography.titleMedium)
            }
            Text(if(annual) "Un año completo de Premium con una renovación al año." else "Acceso Premium con renovación mensual.",
                style=MaterialTheme.typography.bodyMedium)
            if(plan.phases.size>1 || plan.phases.firstOrNull()?.recurrence != com.fadetechs.conviene.billing.Recurrence.INFINITE)
                Text(plan.price,style=MaterialTheme.typography.bodyMedium,color=AppColors.muted)
            if(plan.hasTrial) Text("La prueba gratuita depende de tu elegibilidad en Google Play.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=onSelect,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("subscribe_${plan.offer.basePlanId}"),
                shape=RoundedCornerShape(100.dp),border=BorderStroke(if(annual) 2.dp else 1.dp,if(enabled) accent else AppColors.line),
                contentPadding=PaddingValues(horizontal=16.dp,vertical=14.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=AppColors.cream)) {
                Text(if(plan.hasTrial) "Ver prueba del plan ${plan.title.lowercase()}" else "Elegir plan ${plan.title.lowercase()}",fontWeight=FontWeight.SemiBold)
            }
            Text(plan.renewal,style=MaterialTheme.typography.bodySmall,color=AppColors.muted)
        }
    }
}
