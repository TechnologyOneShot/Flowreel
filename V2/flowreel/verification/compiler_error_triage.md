# Compiler-error triage (whole project, no Android/Compose/Maven jars)

Generated from a real `kotlinc` 2.2.21 run over 213 sources. Errors are *expected*: the libraries are not on the classpath. The point was to find errors that are **not** caused by that — a project-only defect such as a symbol defined nowhere.

**4469 compiler errors in total.** No project-only defect was found in them. One real defect (a corrupted `DownloadsUiState.kt`) was found earlier by the *undefined-symbol* analysis of the same output and has been fixed (see `VERIFICATION_REPORT.md` §4).

| Kind | Count | Disposition |
|---|---:|---|
| unresolved reference | 4079 | Members/types of Android, Compose, Hilt, Room, Media3, OkHttp, Retrofit, serialization, WorkManager, Paging, Truth (jars not available here). Reviewed name-by-name against `undefined_symbols_baseline.txt`: 121 names, all external. |
| cannot infer a type argument | 200 | Cascade: the arguments' types were unresolved library types. |
| 'overrides nothing' | 34 | Cascade: the supertype is a library class/interface (NetworkCallback, RemoteMediator, PagingSource, CoroutineWorker, Interceptor, Authenticator, Player.Listener, ViewModel). None extends a project type. |
| illegal annotation class | 31 | Cascade: the annotation (@Composable, @Inject, @Entity ...) is a library class. |
| suspend call outside a coroutine | 21 | Cascade: the enclosing lambda belongs to an unresolved library function (`runTest`, `LaunchedEffect`, `viewModelScope.launch`), so it was not treated as suspend. |
| 'cannot access ... it is internal in file' | 18 | Cascade: `@Serializable` (unresolved) bound to a default typealias. |
| argument type mismatch | 15 | Cascade: the actual type was `Any`/`MatchGroup`/an error type because the value came from an unresolved library call (`collectAsState`, `prefs[...]`, `inputData`, `tokenResponse`). One entry looked real (`errorCode = parsed?.code`: Int? vs String?) and was checked: `ApiErrorBody.code` is `String`, so it is `String?` in a real compile. |
| receiver type mismatch | 15 | Cascade: `error?.let {}` where the local `val error by ...collectAsState()` was unresolved, so `error` bound to stdlib's `error()`; `mediaSession?.run`, Room builder `apply {}`, etc. |
| annotation argument not a constant | 15 | Cascade: `@OptIn(ExperimentalMaterial3Api::class)` — the class is a library class. |
| no value passed for parameter | 7 | Cascade: `Result.success()` bound to Kotlin's `Result` because WorkManager's `ListenableWorker.Result` was unresolved; `SharedPreferences.Editor.apply()` bound to the stdlib `apply(block)`. |
| override return type | 7 | Cascade: involves `PagingData`/`withContext` results with unresolved library types. |
| return type mismatch | 3 | Cascade: `flatMapLatest` over unresolved `PagingData`. |
| initializer type mismatch | 3 | Cascade: `checkNotNull(savedStateHandle[...])` — `SavedStateHandle` unresolved. |
| 'when' must be exhaustive | 1 | Cascade: `when (loadType)` where `LoadType` (Paging) is unresolved, so it is not known to be an enum. Checked: the code covers REFRESH, PREPEND and APPEND. |
| other kinds | 20 | Lines of the same unresolved-type cascades with other wording; none examined as a separate defect. |

**How thorough this was:** for each non-`unresolved reference` kind, between 7 and 40 examples were read with their source lines; the remainder were classified by identical message pattern and were **not each read individually**. This analysis cannot see a wrong signature or a mismatch involving a library type — a real build still has to.
