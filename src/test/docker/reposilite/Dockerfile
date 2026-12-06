FROM dzikoysk/reposilite:3.6.8

# The CodeMC plugin: repository endpoints for the bot, routing of the shared repositories.
ARG PLUGIN_URL
ADD --chmod=644 ${PLUGIN_URL} /app/data/plugins/codemc-reposilite.jar
