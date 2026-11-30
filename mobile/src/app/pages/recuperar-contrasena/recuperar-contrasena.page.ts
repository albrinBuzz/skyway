import { Component, OnDestroy, inject } from '@angular/core';
import { AbstractControl, FormBuilder, ValidationErrors, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { ToastController } from '@ionic/angular';
import { firstValueFrom } from 'rxjs';
import { addIcons } from 'ionicons';
import {
  airplane,
  alertCircle,
  arrowBackOutline,
  arrowForwardOutline,
  checkmarkCircle,
  eyeOffOutline,
  eyeOutline,
  informationCircleOutline,
  keyOutline,
  lockClosedOutline,
  mailOutline,
  refreshOutline,
  shieldCheckmarkOutline,
  timeOutline
} from 'ionicons/icons';
import { ApiService } from '../../core/api.service';
import { AuthStore } from '../../core/auth.store';
import { errorMessage } from '../../core/ui';

addIcons({
  airplane,
  alertCircle,
  arrowBackOutline,
  arrowForwardOutline,
  checkmarkCircle,
  eyeOffOutline,
  eyeOutline,
  informationCircleOutline,
  keyOutline,
  lockClosedOutline,
  mailOutline,
  refreshOutline,
  shieldCheckmarkOutline,
  timeOutline
});

const TOKEN_PATTERN = /^[A-Za-z0-9_-]{32,128}$/;

function letraYNumeroValidator(control: AbstractControl): ValidationErrors | null {
  const val = control.value;
  if (!val) return null;
  const str = String(val);
  const tieneLetra = /[a-zA-ZÀ-ÿ]/.test(str);
  const tieneNumero = /\d/.test(str);
  return tieneLetra && tieneNumero ? null : { letraYNumero: true };
}

function contrasenasCoincidenValidator(group: AbstractControl): ValidationErrors | null {
  const pass = group.get('nuevaContrasena')?.value;
  const conf = group.get('confirmarContrasena')?.value;
  if (!pass || !conf) return null;
  return pass === conf ? null : { passwordsMismatch: true };
}

@Component({
  selector: 'app-recuperar-contrasena',
  standalone: false,
  templateUrl: './recuperar-contrasena.page.html',
  styleUrls: ['./recuperar-contrasena.page.scss']
})
export class RecuperarContrasenaPage implements OnDestroy {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly api = inject(ApiService);
  private readonly store = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly toastCtrl = inject(ToastController);

  paso: 'solicitar' | 'restablecer' = 'solicitar';
  busy = false;
  reenvioBusy = false;
  error = '';
  infoMensaje = '';
  restablecidoExitoso = false;
  mostrarNuevaContrasena = false;
  mostrarConfirmarContrasena = false;
  reenvioSegundos = 0;
  correoSolicitado = '';

  private countdownTimer: ReturnType<typeof setInterval> | null = null;

  solicitarForm = this.fb.group({
    correoElectronico: [
      (this.store.lastEmail || '').trim(),
      [Validators.required, Validators.email, Validators.maxLength(100)]
    ]
  });

  restablecerForm = this.fb.group(
    {
      token: ['', [Validators.required, Validators.pattern(TOKEN_PATTERN)]],
      nuevaContrasena: [
        '',
        [Validators.required, Validators.minLength(8), Validators.maxLength(72), letraYNumeroValidator]
      ],
      confirmarContrasena: ['', [Validators.required]]
    },
    { validators: [contrasenasCoincidenValidator] }
  );

  ionViewWillEnter(): void {
    if (this.store.authenticated) {
      void this.router.navigateByUrl('/inicio', { replaceUrl: true });
    }
  }

  ngOnDestroy(): void {
    this.detenerCuentaRegresiva();
  }

  onCorreoInput(event: unknown): void {
    const rawTarget = (event as { target?: { value?: unknown } })?.target?.value;
    const raw =
      typeof rawTarget === 'string'
        ? rawTarget
        : this.solicitarForm.controls.correoElectronico.value;
    const trimmed = raw.trim();
    if (trimmed !== raw) {
      this.solicitarForm.controls.correoElectronico.setValue(trimmed);
    }
  }

  onTokenInput(event: unknown): void {
    const rawTarget = (event as { target?: { value?: unknown } })?.target?.value;
    const raw = typeof rawTarget === 'string' ? rawTarget : this.restablecerForm.controls.token.value;
    const trimmed = raw.trim();
    if (trimmed !== raw) {
      this.restablecerForm.controls.token.setValue(trimmed);
    }
  }

  toggleMostrarNuevaContrasena(): void {
    this.mostrarNuevaContrasena = !this.mostrarNuevaContrasena;
  }

  toggleMostrarConfirmarContrasena(): void {
    this.mostrarConfirmarContrasena = !this.mostrarConfirmarContrasena;
  }

  irAPasoRestablecer(): void {
    this.error = '';
    this.paso = 'restablecer';
  }

  volverASolicitar(): void {
    this.error = '';
    this.paso = 'solicitar';
  }

  async solicitar(): Promise<void> {
    if (this.solicitarForm.invalid || this.busy) {
      this.solicitarForm.markAllAsTouched();
      return;
    }

    const correo = this.solicitarForm.controls.correoElectronico.getRawValue().trim().toLowerCase();
    this.busy = true;
    this.error = '';
    this.infoMensaje = '';

    try {
      const res = await firstValueFrom(this.api.solicitarRecuperacion(correo));
      this.correoSolicitado = correo;
      this.infoMensaje = res.mensaje;
      this.paso = 'restablecer';
      this.iniciarCuentaRegresiva(res.segundosEsperaReenvio > 0 ? res.segundosEsperaReenvio : 60);
    } catch (e) {
      this.error = errorMessage(e);
    } finally {
      this.busy = false;
    }
  }

  async reenviarToken(): Promise<void> {
    if (this.reenvioSegundos > 0 || this.busy || this.reenvioBusy) {
      return;
    }

    const correo =
      this.correoSolicitado ||
      this.solicitarForm.controls.correoElectronico.getRawValue().trim().toLowerCase();
    if (!correo) {
      this.volverASolicitar();
      return;
    }

    this.reenvioBusy = true;
    this.error = '';

    try {
      const res = await firstValueFrom(this.api.solicitarRecuperacion(correo));
      this.correoSolicitado = correo;
      this.infoMensaje = res.mensaje;
      this.iniciarCuentaRegresiva(res.segundosEsperaReenvio > 0 ? res.segundosEsperaReenvio : 60);
    } catch (e) {
      this.error = errorMessage(e);
    } finally {
      this.reenvioBusy = false;
    }
  }

  async restablecer(): Promise<void> {
    if (this.restablecerForm.invalid || this.busy) {
      this.restablecerForm.markAllAsTouched();
      return;
    }

    const raw = this.restablecerForm.getRawValue();
    const tokenLimpio = raw.token.trim();

    this.busy = true;
    this.error = '';

    try {
      const res = await firstValueFrom(
        this.api.restablecerContrasena(tokenLimpio, raw.nuevaContrasena, raw.confirmarContrasena)
      );
      this.restablecidoExitoso = true;
      this.detenerCuentaRegresiva();
      const toast = await this.toastCtrl.create({
        message: res.mensaje,
        duration: 3500,
        position: 'top',
        color: 'success'
      });
      await toast.present();
      void this.router.navigateByUrl('/login', { replaceUrl: true });
    } catch (e) {
      this.error = errorMessage(e);
    } finally {
      this.busy = false;
    }
  }

  private iniciarCuentaRegresiva(segundos: number): void {
    this.detenerCuentaRegresiva();
    this.reenvioSegundos = Math.max(0, Math.ceil(segundos));
    if (this.reenvioSegundos <= 0) {
      return;
    }
    this.countdownTimer = setInterval(() => {
      this.reenvioSegundos -= 1;
      if (this.reenvioSegundos <= 0) {
        this.reenvioSegundos = 0;
        this.detenerCuentaRegresiva();
      }
    }, 1000);
  }

  private detenerCuentaRegresiva(): void {
    if (this.countdownTimer !== null) {
      clearInterval(this.countdownTimer);
      this.countdownTimer = null;
    }
  }
}
