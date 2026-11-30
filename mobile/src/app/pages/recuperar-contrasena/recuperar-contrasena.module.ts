import { NgModule } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { IonicModule } from '@ionic/angular';
import { RecuperarContrasenaPage } from './recuperar-contrasena.page';

@NgModule({
  declarations: [RecuperarContrasenaPage],
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    IonicModule,
    RouterModule.forChild([{ path: '', component: RecuperarContrasenaPage }])
  ]
})
export class RecuperarContrasenaPageModule {}
