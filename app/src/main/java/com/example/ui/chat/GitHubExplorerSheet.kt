package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatAttachment
import com.example.data.GitHubClient
import com.example.data.GitHubCommitSummary
import com.example.data.GitHubContentEntry
import com.example.data.GitHubIssueSummary
import com.example.data.GitHubRepoRef
import com.example.data.GitHubRepoSummary
import com.example.data.GitHubViewer
import com.example.data.parseGitHubRepoRef
import kotlinx.coroutines.launch

private enum class GitHubRepoTab(val label: String) {
    FILES("Files"),
    ISSUES("Issues & PRs"),
    COMMITS("Commits"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GitHubExplorerBottomSheet(
    gitHubClient: GitHubClient,
    onAttachContext: (ChatAttachment.GitHubContext) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    val hasToken = remember(gitHubClient) { gitHubClient.hasConfiguredToken() }
    var viewer by remember { mutableStateOf<GitHubViewer?>(null) }
    var searchInput by remember { mutableStateOf("") }
    var repoResults by remember { mutableStateOf<List<GitHubRepoSummary>>(emptyList()) }
    var repoListHeading by remember { mutableStateOf(if (hasToken) "Your Repositories" else "Search Results") }

    var selectedRepo by remember { mutableStateOf<GitHubRepoSummary?>(null) }
    var activeTab by remember { mutableStateOf(GitHubRepoTab.FILES) }
    var currentPath by remember { mutableStateOf("") }
    var directoryEntries by remember { mutableStateOf<List<GitHubContentEntry>>(emptyList()) }
    var rootEntries by remember { mutableStateOf<List<GitHubContentEntry>>(emptyList()) }
    var openIssues by remember { mutableStateOf<List<GitHubIssueSummary>>(emptyList()) }
    var recentCommits by remember { mutableStateOf<List<GitHubCommitSummary>>(emptyList()) }

    var isLoading by remember { mutableStateOf(false) }
    var isAttaching by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasToken) {
        if (hasToken) {
            isLoading = true
            errorMessage = null
            gitHubClient.fetchViewer().onSuccess { viewer = it }
            gitHubClient.fetchAuthenticatedRepos()
                .onSuccess { repos ->
                    repoResults = repos
                    repoListHeading = "Your Repositories"
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Failed loading your repositories."
                }
            isLoading = false
        }
    }

    fun loadDirectory(repo: GitHubRepoSummary, path: String) {
        scope.launch {
            isLoading = true
            errorMessage = null
            val ref = GitHubRepoRef(repo.owner, repo.name)
            gitHubClient.fetchDirectoryContents(ref, path)
                .onSuccess { entries ->
                    currentPath = path
                    directoryEntries = entries
                    if (path.isEmpty()) rootEntries = entries
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Could not load folder contents."
                }
            isLoading = false
        }
    }

    fun openRepository(ref: GitHubRepoRef) {
        scope.launch {
            isLoading = true
            errorMessage = null
            val repoResult = gitHubClient.fetchRepository(ref)
            val repo = repoResult.getOrElse { err ->
                errorMessage = err.localizedMessage ?: "Could not open ${ref.fullName}."
                isLoading = false
                return@launch
            }
            selectedRepo = repo
            activeTab = GitHubRepoTab.FILES
            currentPath = ""
            openIssues = emptyList()
            recentCommits = emptyList()
            gitHubClient.fetchDirectoryContents(ref, "")
                .onSuccess { entries ->
                    directoryEntries = entries
                    rootEntries = entries
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Could not load repository files."
                }
            isLoading = false
        }
    }

    fun loadIssues(repo: GitHubRepoSummary) {
        scope.launch {
            isLoading = true
            errorMessage = null
            gitHubClient.fetchOpenIssues(GitHubRepoRef(repo.owner, repo.name))
                .onSuccess { openIssues = it }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Could not load issues."
                }
            isLoading = false
        }
    }

    fun loadCommits(repo: GitHubRepoSummary) {
        scope.launch {
            isLoading = true
            errorMessage = null
            gitHubClient.fetchRecentCommits(GitHubRepoRef(repo.owner, repo.name))
                .onSuccess { recentCommits = it }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Could not load commits."
                }
            isLoading = false
        }
    }

    fun submitQuery() {
        val raw = searchInput.trim()
        if (raw.isEmpty()) return
        val directRef = parseGitHubRepoRef(raw)
        if (directRef != null) {
            openRepository(directRef)
            return
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            selectedRepo = null
            gitHubClient.searchRepositories(raw)
                .onSuccess { repos ->
                    repoResults = repos
                    repoListHeading = "Search Results (${repos.size})"
                    if (repos.isEmpty()) {
                        errorMessage = "No public repositories matched \"$raw\"."
                    }
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage ?: "GitHub search failed."
                }
            isLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Sheet header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (selectedRepo != null) {
                    IconButton(
                        onClick = {
                            selectedRepo = null
                            errorMessage = null
                        },
                        modifier = Modifier.testTag("github_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to repository search",
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedRepo?.fullName ?: stringResource(R.string.github_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            selectedRepo != null -> "Branch: ${selectedRepo?.defaultBranch}"
                            viewer != null -> "Signed in as @${viewer?.login}"
                            hasToken -> "Authenticated via GITHUB_TOKEN"
                            else -> "Public repositories · Set GITHUB_TOKEN in Secrets for private repos"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Search / Open input bar (always visible when browsing discovery)
            if (selectedRepo == null) {
                val parsedDirect = remember(searchInput) { parseGitHubRepoRef(searchInput) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.github_search_placeholder),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitQuery() }),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("github_search_input"),
                    )

                    Button(
                        onClick = ::submitQuery,
                        enabled = searchInput.isNotBlank() && !isLoading,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("github_search_submit_button"),
                    ) {
                        Text(
                            text = stringResource(
                                if (parsedDirect != null) R.string.github_open_repo else R.string.github_search_action,
                            ),
                        )
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_error_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            if (isAttaching) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Preparing GitHub context for GrokBot…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val repo = selectedRepo
            if (repo == null) {
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (repoResults.isEmpty()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Bring any GitHub repository into chat",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Paste a repository slug like kotlin/kotlinx.coroutines, a full GitHub URL, or search by keyword to inspect files, READMEs, issues, PRs, and commits.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = repoListHeading,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(repoResults, key = { it.fullName }) { item ->
                            RepoSummaryCard(
                                repo = item,
                                onClick = { openRepository(GitHubRepoRef(item.owner, item.name)) },
                            )
                        }
                    }
                }
            } else {
                // Repository detail & attach overview CTA
                if (repo.description.isNotBlank()) {
                    Text(
                        text = repo.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (repo.language.isNotBlank()) {
                        RepoStatPill(label = repo.language)
                    }
                    RepoStatPill(label = "${repo.stars} stars")
                    RepoStatPill(label = "${repo.forks} forks")
                    RepoStatPill(label = "${repo.openIssuesCount} open")
                }

                Button(
                    onClick = {
                        scope.launch {
                            isAttaching = true
                            errorMessage = null
                            gitHubClient.fetchRepoOverviewAttachment(repo, rootEntries)
                                .onSuccess { attachment ->
                                    onAttachContext(attachment)
                                    onDismiss()
                                }
                                .onFailure { err ->
                                    errorMessage = err.localizedMessage ?: "Failed building repository overview."
                                }
                            isAttaching = false
                        }
                    },
                    enabled = !isAttaching,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("github_attach_overview_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.github_attach_overview))
                }

                // Tabs: Files, Issues & PRs, Commits
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    GitHubRepoTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = {
                                activeTab = tab
                                errorMessage = null
                                when (tab) {
                                    GitHubRepoTab.FILES -> {
                                        if (directoryEntries.isEmpty()) loadDirectory(repo, currentPath)
                                    }
                                    GitHubRepoTab.ISSUES -> {
                                        if (openIssues.isEmpty()) loadIssues(repo)
                                    }
                                    GitHubRepoTab.COMMITS -> {
                                        if (recentCommits.isEmpty()) loadCommits(repo)
                                    }
                                }
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("github_tab_${tab.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    when (activeTab) {
                        GitHubRepoTab.FILES -> {
                            if (currentPath.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable {
                                            val parent = currentPath.substringBeforeLast('/', missingDelimiterValue = "")
                                            loadDirectory(repo, parent)
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                        .testTag("github_parent_folder_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Up one folder",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "/$currentPath",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp),
                                contentPadding = PaddingValues(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(directoryEntries, key = { it.path }) { entry ->
                                    RepoContentRow(
                                        entry = entry,
                                        enabled = !isAttaching,
                                        onClick = {
                                            if (entry.isDirectory) {
                                                loadDirectory(repo, entry.path)
                                            } else {
                                                scope.launch {
                                                    isAttaching = true
                                                    errorMessage = null
                                                    gitHubClient.fetchFileAttachment(repo, entry.path)
                                                        .onSuccess { attachment ->
                                                            onAttachContext(attachment)
                                                            onDismiss()
                                                        }
                                                        .onFailure { err ->
                                                            errorMessage = err.localizedMessage
                                                                ?: "Could not attach ${entry.name}."
                                                        }
                                                    isAttaching = false
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        GitHubRepoTab.ISSUES -> {
                            if (openIssues.isEmpty()) {
                                Text(
                                    text = "No open issues or pull requests found in this repository.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 280.dp),
                                    contentPadding = PaddingValues(bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(openIssues, key = { it.number }) { issue ->
                                        RepoIssueRow(
                                            issue = issue,
                                            enabled = !isAttaching,
                                            onClick = {
                                                scope.launch {
                                                    isAttaching = true
                                                    errorMessage = null
                                                    gitHubClient.fetchIssueAttachment(repo, issue)
                                                        .onSuccess { attachment ->
                                                            onAttachContext(attachment)
                                                            onDismiss()
                                                        }
                                                        .onFailure { err ->
                                                            errorMessage = err.localizedMessage
                                                                ?: "Could not attach #${issue.number}."
                                                        }
                                                    isAttaching = false
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        GitHubRepoTab.COMMITS -> {
                            if (recentCommits.isEmpty()) {
                                Text(
                                    text = "No commits available for this repository.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp),
                                )
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        onAttachContext(gitHubClient.buildCommitsAttachment(repo, recentCommits))
                                        onDismiss()
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_attach_commits_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Commit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.github_attach_commits))
                                }

                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp),
                                    contentPadding = PaddingValues(bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    items(recentCommits, key = { it.shortSha + it.dateIso }) { commit ->
                                        RepoCommitRow(commit = commit)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun RepoSummaryCard(
    repo: GitHubRepoSummary,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("github_repo_item_${repo.fullName.replace("/", "_")}"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = repo.fullName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (repo.isPrivate) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Private repository",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (repo.description.isNotBlank()) {
                    Text(
                        text = repo.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (repo.language.isNotBlank()) {
                        Text(
                            text = repo.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = repo.stars.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RepoStatPill(label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun RepoContentRow(
    entry: GitHubContentEntry,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                contentDescription = null,
                tint = if (entry.isDirectory) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!entry.isDirectory && entry.sizeBytes > 0) {
                    val kb = maxOf(1L, entry.sizeBytes / 1024L)
                    Text(
                        text = "$kb KB · Tap to attach",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = if (entry.isDirectory) Icons.Rounded.ChevronRight else Icons.Rounded.AddCircleOutline,
                contentDescription = if (entry.isDirectory) "Open folder" else "Attach file",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RepoIssueRow(
    issue: GitHubIssueSummary,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (issue.isPullRequest) {
                    Icons.AutoMirrored.Rounded.CallSplit
                } else {
                    Icons.Rounded.BugReport
                },
                contentDescription = null,
                tint = if (issue.isPullRequest) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "#${issue.number} ${issue.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${if (issue.isPullRequest) "PR" else "Issue"} · @${issue.authorLogin} · ${issue.commentsCount} comments",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.AddCircleOutline,
                contentDescription = "Attach issue or pull request",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RepoCommitRow(commit: GitHubCommitSummary) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = commit.shortSha,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = commit.headline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${commit.authorName} · ${commit.dateIso}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
