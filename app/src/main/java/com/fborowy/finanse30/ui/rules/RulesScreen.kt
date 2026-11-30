package com.fborowy.finanse30.ui.rules

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.ui.components.BackTopBar

@Composable
fun RulesScreen(
    onBack: () -> Unit,
    viewModel: RulesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.rules_title), onBack) },
    ) { padding ->
        if (state.isLoaded && state.rules.isEmpty()) {
            Text(
                text = stringResource(R.string.rules_empty),
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
                items(state.rules, key = { it.rule.id }) { item ->
                    ListItem(
                        headlineContent = { Text(item.rule.keyword) },
                        supportingContent = { RuleDetails(item) },
                    )
                }
            }
        }
    }
}

/** What the rule fills in, and the title it gives when it has one. */
@Composable
private fun RuleDetails(item: RuleItem) {
    val type = when (item.type) {
        TransactionType.EXPENSE -> R.string.type_expense
        TransactionType.INCOME -> R.string.type_income
        null -> R.string.type_transfer
    }
    Column {
        Text(stringResource(R.string.rule_target, stringResource(type), item.targetName))
        item.rule.title?.let { Text(stringResource(R.string.rule_title_value, it)) }
    }
}
