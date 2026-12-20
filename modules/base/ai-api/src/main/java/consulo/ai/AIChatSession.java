/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.ai;

import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A conversation with tool calling already wired up: when the model asks for tools, they are run and
 * the results are fed back automatically until it produces a final answer.
 * <p>
 * Deliberately free of UI, so the loop can be tested headlessly and reused by anything that wants a
 * conversation - the tool window is only one caller.
 *
 * @author VISTALL
 * @since 2026-08-04
 */
public final class AIChatSession {
    /**
     * Guards against a model that keeps asking for tools forever.
     */
    private static final int MAX_TOOL_ROUNDS = 16;

    private final Project myProject;
    private final AIProvider myProvider;
    private final AIModel myModel;
    private volatile @Nullable CompletableFuture<AIResponse> myAnswer;
    private final List<AIMessage> myMessages = new ArrayList<>();
    private final String myId;

    private @Nullable String mySystemPrompt;
    private boolean myToolsEnabled = true;
    private @Nullable Path myWorkingDirectory;
    private @Nullable String myEffort;

    public AIChatSession(Project project, AIProvider provider, AIModel model) {
        this(project, provider, model, UUID.randomUUID().toString(), List.of());
    }

    /**
     * Continues a conversation: the provider sees the {@code id} it saw before, and a provider which keeps no state of
     * its own gets the {@code history} sent along.
     */
    public AIChatSession(Project project, AIProvider provider, AIModel model, String id, List<AIMessage> history) {
        myProject = project;
        myProvider = provider;
        myModel = model;
        myId = id;
        myMessages.addAll(history);
        String basePath = project.getBasePath();
        myWorkingDirectory = basePath == null ? null : Path.of(basePath);
    }

    /**
     * Where the provider works on files - the project directory by default.
     */
    public AIChatSession workingDirectory(@Nullable Path workingDirectory) {
        myWorkingDirectory = workingDirectory;
        return this;
    }

    public @Nullable Path getWorkingDirectory() {
        return myWorkingDirectory;
    }

    /**
     * The {@linkplain AIEffortLevel#id() effort} of the model - null for the provider's own default.
     */
    public AIChatSession effort(@Nullable String effort) {
        myEffort = effort;
        return this;
    }

    public @Nullable String getEffort() {
        return myEffort;
    }

    public AIChatSession systemPrompt(@Nullable String systemPrompt) {
        mySystemPrompt = systemPrompt;
        return this;
    }

    public AIChatSession toolsEnabled(boolean toolsEnabled) {
        myToolsEnabled = toolsEnabled;
        return this;
    }

    public AIModel getModel() {
        return myModel;
    }

    public AIProvider getProvider() {
        return myProvider;
    }

    /**
     * Goes on from the {@code history} instead of the messages so far - an edited message is sent again from the point
     * it was written at. The provider forgets what it kept of the conversation.
     */
    public void startOver(List<AIMessage> history) {
        myMessages.clear();
        myMessages.addAll(history);
        myProvider.getType().startOver(myProvider, myId, List.copyOf(history));
    }

    /**
     * Identifies the conversation towards the provider, which may keep state of its own for it.
     */
    public String getId() {
        return myId;
    }

    /**
     * Full history, including the tool traffic, so a UI can show what the model actually did.
     */
    public List<AIMessage> getMessages() {
        return List.copyOf(myMessages);
    }

    public void clear() {
        myMessages.clear();
        myProvider.getType().closeSession(myProvider, myId);
    }

    /**
     * Ends the conversation: the provider drops whatever it kept for it.
     */
    public void close() {
        myProvider.getType().closeSession(myProvider, myId);
    }

    /**
     * Adds the message and drives the conversation until the model stops asking for tools.
     */
    /**
     * Stops the answer on its way - the future of {@link #send} fails with a {@link java.util.concurrent.CancellationException}.
     */
    public void cancel() {
        CompletableFuture<AIResponse> answer = myAnswer;
        if (answer != null) {
            answer.cancel(false);
        }
    }

    public CompletableFuture<AIResponse> send(String text, @Nullable AIStreamListener listener) {
        myMessages.add(AIMessage.user(text));
        return round(listener, 0);
    }

    /**
     * Sends a message of more than text - the files and selections the user attached go along.
     */
    public CompletableFuture<AIResponse> send(List<AIContent> content, @Nullable AIStreamListener listener) {
        myMessages.add(new AIMessage(AIRole.USER, content));
        return round(listener, 0);
    }

    private CompletableFuture<AIResponse> round(@Nullable AIStreamListener listener, int round) {
        List<AITool> tools = myToolsEnabled && myModel.hasCapability(AIModelCapability.TOOL_USE)
            ? AIToolManager.getInstance().getTools(myProject)
            : List.of();

        AIRequest request = AIRequest.builder(myModel)
            .systemPrompt(mySystemPrompt == null ? "" : mySystemPrompt)
            .messages(myMessages)
            .tools(tools)
            .sessionId(myId)
            .workingDirectory(myWorkingDirectory)
            .effort(myEffort)
            .build();

        CompletableFuture<AIResponse> answer = myProvider.chat(request, listener);
        myAnswer = answer;
        return answer.thenCompose(response -> {
            myMessages.add(response.message());

            if (response.stopReason() != AIStopReason.TOOL_USE || response.getToolUses().isEmpty()) {
                return CompletableFuture.completedFuture(response);
            }
            if (round >= MAX_TOOL_ROUNDS) {
                myMessages.add(AIMessage.user("Tool call limit of " + MAX_TOOL_ROUNDS + " rounds reached."));
                return CompletableFuture.completedFuture(response);
            }

            return runTools(response, listener).thenCompose(ignored -> round(listener, round + 1));
        });
    }

    private CompletableFuture<Void> runTools(AIResponse response, @Nullable AIStreamListener listener) {
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);

        for (AIContent.ToolUse toolUse : response.getToolUses()) {
            chain = chain.thenCompose(ignored -> callTool(toolUse, listener));
        }
        return chain;
    }

    private CompletableFuture<Void> callTool(AIContent.ToolUse toolUse, @Nullable AIStreamListener listener) {
        AITool tool = AIToolManager.getInstance().findTool(myProject, toolUse.toolName());
        if (tool == null) {
            addToolResult(toolUse, AIToolResult.error("No such tool: " + toolUse.toolName()), listener);
            return CompletableFuture.completedFuture(null);
        }

        // a failing tool is reported back to the model rather than aborting the conversation
        return tool.call(myProject, toolUse.argumentsJson())
            .exceptionally(throwable -> AIToolResult.error(String.valueOf(throwable.getMessage())))
            .thenAccept(result -> addToolResult(toolUse, result, listener));
    }

    private void addToolResult(AIContent.ToolUse toolUse, AIToolResult result, @Nullable AIStreamListener listener) {
        AIContent.ToolResult toolResult = AIContent.toolResult(toolUse.id(), result.content(), result.error());
        myMessages.add(AIMessage.of(AIRole.USER, toolResult));
        if (listener != null) {
            listener.onToolResult(toolUse, toolResult);
        }
    }
}
