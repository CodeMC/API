FROM dzikoysk/reposilite:3.6.8

# The CodeMC plugin: repository endpoints for the bot, routing of the shared repositories.
ARG PLUGIN_URL
# The directory first: ADD --chmod would create it without the execute bit.
RUN mkdir -p -m 755 /app/data/plugins
ADD --chmod=644 ${PLUGIN_URL} /app/data/plugins/codemc-reposilite.jar
