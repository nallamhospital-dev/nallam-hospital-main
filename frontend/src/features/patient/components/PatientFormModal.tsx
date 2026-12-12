import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Save } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { PATIENTS_KEY, updatePatient, type Patient } from '../api';
import { formOf, patientSchema, requestOf, type PatientForm } from '../schemas';
import { PatientFields } from './PatientFields';

const FORM = 'patient-edit';

/** Edit patient (demo openPatientForm with a patient): the Patient ID never changes. */
export function PatientFormModal({ patient, onClose }: { patient: Patient; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const {
    register,
    control,
    setValue,
    handleSubmit,
    formState: { errors },
  } = useForm<PatientForm>({
    resolver: zodResolver(patientSchema),
    defaultValues: formOf(patient),
  });
  const save = useMutation({
    mutationFn: (form: PatientForm) => updatePatient(patient.id, requestOf(form), patient.version),
    onSuccess: (saved) => {
      queryClient.setQueryData([...PATIENTS_KEY, String(saved.id)], saved);
      void queryClient.invalidateQueries({ queryKey: PATIENTS_KEY });
      toast('Patient details updated.', 'success');
      onClose();
    },
  });
  return (
    <Modal
      title={`Edit patient — ${patient.uhid}`}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            Save changes
          </Button>
        </>
      }
    >
      <form
        id={FORM}
        noValidate
        onSubmit={(e) =>
          void handleSubmit((form) => {
            save.mutate(form);
          })(e)
        }
      >
        {save.isError ? (
          <Alert tone="danger">
            {save.error instanceof ApiRequestError
              ? save.error.message
              : 'The server could not be reached. Check the network and try again.'}
          </Alert>
        ) : null}
        <PatientFields
          register={register}
          control={control}
          setValue={setValue}
          errors={errors}
          excludeId={patient.id}
        />
      </form>
    </Modal>
  );
}
