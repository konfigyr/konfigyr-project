import { createOpenAPIPage } from 'fumadocs-openapi/ui';
import { ApiParameters } from './parameters';
import { ApiResponses } from './responses';
import { ApiSchema } from './schema';

export const ApiPage = createOpenAPIPage({
  playground: {
    enabled: false,
  },
  components: {
    SchemaUI: ApiSchema,
  },
  content: {
    renderOperationLayout: slots => (
      <div className="flex flex-col gap-6 @4xl:flex-row @4xl:items-start">
        <div className="min-w-0 flex-1 prose-no-margin">
          {slots.header}
          {slots.description}
          {slots.apiPlayground}
          {slots.authSchemes}
          <ApiParameters />
          {slots.body}
          <ApiResponses />
          {slots.callbacks}
        </div>
        <div className="@4xl:w-[400px]">
          {slots.apiExample}
        </div>
      </div>
    ),
  },
});
